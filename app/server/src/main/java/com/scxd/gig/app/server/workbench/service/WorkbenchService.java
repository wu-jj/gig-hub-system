package com.scxd.gig.app.server.workbench.service;

import com.scxd.gig.app.server.security.AppDirectorAccess;
import com.scxd.gig.app.server.workbench.dto.WorkbenchGroupsDTO;
import com.scxd.gig.app.server.workbench.dto.WorkbenchGroupsDTO.DateGroup;
import com.scxd.gig.app.server.workbench.dto.WorkbenchOrdersDTO;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Cursor;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Filter;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Dimensions;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.PendingCounts;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.PositionedOrder;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.util.JsonUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** 组装主任 App 工作台的日期摘要与组内工单。 */
@Service
@RequiredArgsConstructor
public class WorkbenchService {

    private final AppDirectorAccess directorAccess;
    private final WorkbenchOrderRepository orderRepository;

    /** 日期分组与待处理摘要在同一数据库快照读取。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WorkbenchGroupsDTO groups(Type type, String status, LocalDate from, LocalDate to) {
        return groups(type, status, from, to, Dimensions.EMPTY);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WorkbenchGroupsDTO groups(Type type, String status, LocalDate from, LocalDate to, Dimensions dimensions) {
        long workshopId = directorAccess.requireWorkbenchDirector().workshopId();
        if (from != null && to != null && from.isAfter(to)) {
            throw new ServiceException("开始日期不能晚于结束日期");
        }
        Filter filter = filter(workshopId, type, status, dimensions);
        List<DateGroup> groups = orderRepository.findGroups(filter, from, to);
        PendingCounts pending = orderRepository.countPending(workshopId);
        return new WorkbenchGroupsDTO(groups.stream().mapToLong(DateGroup::count).sum(), groups,
                pending.waitAcceptCount(), pending.waitInspectCount(), pending.prepCount(), pending.activeCount());
    }

    /** 只读取指定日期中的一页，后续请求保持原日期和筛选。 */
    @Transactional(readOnly = true)
    public WorkbenchOrdersDTO orders(Type type, String status, LocalDate date, String cursor, int size) {
        return orders(type, status, date, cursor, size, Dimensions.EMPTY);
    }

    @Transactional(readOnly = true)
    public WorkbenchOrdersDTO orders(Type type, String status, LocalDate date, String cursor, int size, Dimensions dimensions) {
        long workshopId = directorAccess.requireWorkbenchDirector().workshopId();
        if (size < 1 || size > 100) {
            throw new ServiceException("每页工单数量必须在 1 到 100 之间");
        }
        Filter filter = filter(workshopId, type, status, dimensions);
        Cursor after = decodeCursor(cursor, filter, type, date);
        List<PositionedOrder> rows = orderRepository.findOrders(filter, date, after, size + 1);
        String next = rows.size() > size ? encodeCursor(filter, type, rows.get(size - 1).cursor()) : null;
        return new WorkbenchOrdersDTO(rows.stream().limit(size).map(PositionedOrder::order).toList(), next);
    }

    private Filter filter(long workshopId, Type type, String rawStatus, Dimensions dimensions) {
        String status = StringUtils.hasText(rawStatus) ? rawStatus.trim().toUpperCase(Locale.ROOT) : null;
        boolean debug = type != Type.REPAIR && dimensions.faultType() == null && (status == null || matches(DebugOrderStatus.values(), status));
        boolean repair = type != Type.DEBUG && dimensions.product() == null && dimensions.process() == null
                && dimensions.preparationStatus() == null && (status == null || matches(RepairOrderStatus.values(), status));
        if (!debug && !repair) {
            throw new ServiceException("所选业务类型不支持该工单状态");
        }
        return new Filter(workshopId, debug, repair, status, dimensions);
    }

    private boolean matches(Enum<?>[] states, String status) {
        for (Enum<?> state : states) {
            if (state.name().equals(status)) {
                return true;
            }
        }
        return false;
    }

    private String encodeCursor(Filter filter, Type type, Cursor cursor) {
        CursorToken token = new CursorToken(filter.workshopId(), type, filter.status(), filter.dimensions(), cursor.time(), cursor.storageTime(),
                cursor.type(), cursor.id());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(JsonUtil.writeAsString(token).getBytes(StandardCharsets.UTF_8));
    }

    private Cursor decodeCursor(String encoded, Filter filter, Type type, LocalDate date) {
        if (!StringUtils.hasText(encoded)) {
            return null;
        }
        if (encoded.length() > 4096) {
            throw new ServiceException("工单分页游标无效，请刷新重试");
        }
        try {
            String json = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            CursorToken token = JsonUtil.readType(json, CursorToken.class);
            if (token != null && token.workshopId() == filter.workshopId() && token.filterType() == type
                    && Objects.equals(token.dimensions(), filter.dimensions())
                    && Objects.equals(token.status(), filter.status()) && token.time() != null
                    && token.time().toLocalDate().equals(date) && token.storageTime() != null && token.id() > 0
                    && ((filter.debug() && "DEBUG".equals(token.orderType()))
                    || (filter.repair() && "REPAIR".equals(token.orderType())))) {
                return new Cursor(token.time(), token.storageTime(), token.orderType(), token.id());
            }
        } catch (IllegalArgumentException | IOException exception) {
            throw new ServiceException("工单分页游标无效，请刷新重试");
        }
        throw new ServiceException("工单分页游标与当前筛选不一致，请刷新重试");
    }

    /** 工单业务类型筛选。 */
    public enum Type {
        ALL, DEBUG, REPAIR
    }

    private record CursorToken(long workshopId, Type filterType, String status, Dimensions dimensions, LocalDateTime time, LocalDateTime storageTime,
                               String orderType, long id) {
    }
}
