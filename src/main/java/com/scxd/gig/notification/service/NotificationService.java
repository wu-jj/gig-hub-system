package com.scxd.gig.notification.service;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.workflow.service.RosterService;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.notification.command.MessageReadCommand;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.command.query.MessageQueryCommand;
import com.scxd.gig.notification.command.query.TodoQueryCommand;
import com.scxd.gig.notification.dto.MessageDTO;
import com.scxd.gig.notification.dto.TodoDTO;
import com.scxd.gig.notification.entity.BizMessage;
import com.scxd.gig.notification.entity.BizTodo;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.repository.BizMessageRepository;
import com.scxd.gig.notification.repository.BizTodoRepository;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 通知与待办服务。
 *
 * <p>先确保业务结果可查询，再形成通知：消息与待办和业务动作处于同一事务，
 * 业务回滚时一并回滚，不会出现「业务未成但已通知」或「通知有但业务无」的中间态。</p>
 *
 * <p>消息与待办只描述「谁需要处理什么」，打开时仍需按当前权限重新读取业务详情，
 * 因此消息本身不构成数据授权。各账号只读取自己的消息与待办。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final BizMessageRepository bizMessageRepository;

    private final BizTodoRepository bizTodoRepository;

    private final SequenceService sequenceService;

    private final CurrentOperatorService currentOperatorService;

    private final RepairOrderRepository repairOrders;

    private final RosterService roster;

    // ------------------------------------------------------------------
    // 业务侧写入
    // ------------------------------------------------------------------

    /**
     * 登记站内消息。同来源事件、同接收人、同类型只保留一条。
     */
    @Transactional
    public List<BizMessage> notify(NotifyCommand command) {
        if (null == command || null == command.type()) {
            throw new ServiceException("消息类型不能为空");
        }
        if (!StringUtils.hasText(command.eventNo())) {
            throw new ServiceException("来源事件流水不能为空，用于保证同事件不重复通知");
        }
        if (!StringUtils.hasText(command.title())) {
            throw new ServiceException("消息标题不能为空");
        }
        Set<Long> recipients = new LinkedHashSet<>();
        if (null != command.recipientIds()) {
            command.recipientIds().stream().filter(Objects::nonNull).forEach(recipients::add);
        }
        if (recipients.isEmpty()) {
            return List.of();
        }
        List<BizMessage> created = new ArrayList<>();
        for (Long recipientId : recipients) {
            if (bizMessageRepository.existsByEventNoAndRecipientIdAndType(command.eventNo(), recipientId, command.type())) {
                continue;
            }
            BizMessage message = BizMessage.of(sequenceService.nextMessageNo(), command.eventNo(), recipientId,
                    command.type(), command.title(), command.summary(), command.bizType(), command.bizNo(),
                    command.roundNo(), command.version());
            created.add(saveMessage(message));
        }
        return created;
    }

    /**
     * 登记待办。同一负责人、同一类型、同一业务单号已存在时重开，不产生重复项。
     */
    @Transactional
    public BizTodo openTodo(TodoCommand command) {
        if (null == command || null == command.ownerId() || null == command.type()
                || null == command.bizType() || !StringUtils.hasText(command.bizNo())) {
            throw new ServiceException("待办必须包含负责人、类型、业务域与业务单号");
        }
        Optional<BizTodo> existing = bizTodoRepository
                .findByOwnerIdAndTypeAndBizNo(command.ownerId(), command.type(), command.bizNo());
        if (existing.isPresent()) {
            BizTodo todo = existing.get();
            if (TodoStatus.PENDING != todo.getStatus()) {
                todo.reopen();
                return bizTodoRepository.save(todo);
            }
            return todo;
        }
        BizTodo todo = BizTodo.of(sequenceService.nextTodoNo(), command.ownerId(), command.type(),
                command.bizType(), command.bizNo());
        try {
            return bizTodoRepository.saveAndFlush(todo);
        } catch (DataIntegrityViolationException e) {
            log.warn("并发重复登记待办，返回已存在记录，ownerId={}, type={}, bizNo={}",
                    command.ownerId(), command.type(), command.bizNo());
            return bizTodoRepository.findByOwnerIdAndTypeAndBizNo(command.ownerId(), command.type(), command.bizNo())
                    .orElseThrow(() -> new ServiceException("待办登记冲突，请重试"));
        }
    }

    /**
     * 关闭指定负责人的待办。
     */
    @Transactional
    public void closeTodo(Long ownerId, TodoType type, String bizNo, TodoStatus status) {
        if (null == ownerId || null == type || !StringUtils.hasText(bizNo) || null == status) {
            throw new ServiceException("关闭待办必须指定负责人、类型、业务单号与目标状态");
        }
        bizTodoRepository.findByOwnerIdAndTypeAndBizNo(ownerId, type, bizNo).ifPresent(todo -> {
            todo.close(status);
            bizTodoRepository.save(todo);
        });
    }

    /**
     * 关闭某业务单号下指定类型的全部待办，用于单据作废或流程整体结束。
     */
    @Transactional
    public void closeTodos(TodoType type, String bizNo, TodoStatus status) {
        if (null == type || !StringUtils.hasText(bizNo) || null == status) {
            throw new ServiceException("关闭待办必须指定类型、业务单号与目标状态");
        }
        List<BizTodo> todos = bizTodoRepository.findByTypeAndBizNoAndStatus(type, bizNo, TodoStatus.PENDING);
        if (todos.isEmpty()) {
            return;
        }
        todos.forEach(todo -> todo.close(status));
        bizTodoRepository.saveAll(todos);
    }

    /**
     * 使其他负责人的待办失效，用于待检被他人领取、审批已被他人决定等互斥场景。
     */
    @Transactional
    public void invalidateOthers(TodoType type, String bizNo, Long keepOwnerId) {
        List<BizTodo> todos = bizTodoRepository.findByTypeAndBizNoAndStatus(type, bizNo, TodoStatus.PENDING);
        List<BizTodo> invalid = todos.stream()
                .filter(todo -> !todo.getOwnerId().equals(keepOwnerId))
                .toList();
        if (invalid.isEmpty()) {
            return;
        }
        invalid.forEach(todo -> todo.close(TodoStatus.INVALID));
        bizTodoRepository.saveAll(invalid);
    }

    // ------------------------------------------------------------------
    // 本人读取
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Page<MessageDTO> queryMessages(Request<MessageQueryCommand> request) {
        OperatorContext operator = currentOperatorService.current();
        return bizMessageRepository
                .findAll(bizMessageRepository.toSpecification(operator.userId(), request.body()),
                        sortedPageRequest(request))
                .map(MessageDTO::of);
    }

    @Transactional(readOnly = true)
    public long unreadCount() {
        OperatorContext operator = currentOperatorService.current();
        return bizMessageRepository.countByRecipientIdAndReadAtIsNull(operator.userId());
    }

    /**
     * 登记已读回执。重复回执不改变首次已读时间，也不重复扣减未读数。
     */
    @Transactional
    public void read(MessageReadCommand command) {
        OperatorContext operator = currentOperatorService.current();
        List<BizMessage> messages = bizMessageRepository
                .findByMessageNoInAndRecipientId(command.messageNos(), operator.userId());
        if (messages.isEmpty()) {
            return;
        }
        messages.forEach(BizMessage::markRead);
        bizMessageRepository.saveAll(messages);
    }

    @Transactional(readOnly = true)
    public Page<TodoDTO> queryTodos(Request<TodoQueryCommand> request) {
        OperatorContext operator = currentOperatorService.current();
        Page<BizTodo> page = bizTodoRepository.findAll(
                bizTodoRepository.toSpecification(operator.userId(), request.body()), sortedPageRequest(request));
        Map<String, LocalDateTime> dates = confirmationDates(operator, page);
        return page.map(todo -> TodoDTO.of(todo,
                isOwnConfirmation(operator, todo) ? dates.get(todo.getBizNo()) : null));
    }

    /** 仅补充当前页的报修时间。主任须仍有本车间管理权、维修详情权和验收权。 */
    private Map<String, LocalDateTime> confirmationDates(OperatorContext operator, Page<BizTodo> page) {
        if (operator.isAdmin() || !operator.has(BizRole.WORKSHOP_DIRECTOR)
                || operator.workshopId() == null || operator.factoryId() == null
                || !operator.hasPermissions(Set.of(100208L, 100204L))) {
            return Map.of();
        }
        Set<String> numbers = new LinkedHashSet<>();
        for (BizTodo todo : page) {
            if (isOwnConfirmation(operator, todo)) numbers.add(todo.getBizNo());
        }
        if (numbers.isEmpty() || !roster.manages(operator, operator.workshopId())) return Map.of();
        Map<String, LocalDateTime> dates = new HashMap<>();
        repairOrders.findConfirmationDates(operator.factoryId(), operator.workshopId(), operator.userId(), numbers)
                .forEach(row -> dates.put(row.getRepairNo(), row.getDispatchedAt()));
        return dates;
    }

    private boolean isOwnConfirmation(OperatorContext operator, BizTodo todo) {
        return todo.getType() == TodoType.REPAIR_CONFIRM && todo.getBizType() == AuditBusinessType.REPAIR
                && todo.getStatus() == TodoStatus.PENDING && todo.getClosedAt() == null
                && operator.userId().equals(todo.getOwnerId()) && StringUtils.hasText(todo.getBizNo());
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    private BizMessage saveMessage(BizMessage message) {
        try {
            return bizMessageRepository.saveAndFlush(message);
        } catch (DataIntegrityViolationException e) {
            log.warn("并发重复通知，跳过已存在消息，eventNo={}, recipientId={}, type={}",
                    message.getEventNo(), message.getRecipientId(), message.getType());
            return message;
        }
    }

    private PageRequest sortedPageRequest(Request<?> request) {
        return PageRequest.of(request.page() - 1, request.size(),
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
    }
}
