package com.scxd.gig.notification.entity;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.util.TimeUtil;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 待办项。
 * 同一负责人、同一类型、同一业务单号只保留一条；状态由业务动作驱动，
 * 失效待办保留来源与关闭时间，便于追溯任务交接。
 */
@Getter
@Entity
@Table(name = "biz_todo")
public class BizTodo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String todoNo;

    @Column(nullable = false)
    private Long ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private TodoType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AuditBusinessType bizType;

    @Column(nullable = false, length = 32)
    private String bizNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TodoStatus status;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime closedAt;

    protected BizTodo() {
    }

    public static BizTodo of(String todoNo,
                             Long ownerId,
                             TodoType type,
                             AuditBusinessType bizType,
                             String bizNo) {
        BizTodo todo = new BizTodo();
        todo.todoNo = todoNo;
        todo.ownerId = ownerId;
        todo.type = type;
        todo.bizType = bizType;
        todo.bizNo = bizNo;
        todo.status = TodoStatus.PENDING;
        todo.createdAt = TimeUtil.now();
        return todo;
    }

    /**
     * 关闭待办。已关闭的待办不再重复变更，保留首次关闭时间与来源。
     */
    public void close(TodoStatus nextStatus) {
        if (TodoStatus.PENDING != this.status) {
            return;
        }
        this.status = nextStatus;
        this.closedAt = TimeUtil.now();
    }

    /**
     * 重新打开待办。
     * 同一负责人、同一类型、同一业务单号只保留一条记录，原单重派或返工时重开待办；
     * 历史关闭时间由业务事件流水保留，不在待办上覆盖。
     */
    public void reopen() {
        this.status = TodoStatus.PENDING;
        this.closedAt = null;
    }
}
