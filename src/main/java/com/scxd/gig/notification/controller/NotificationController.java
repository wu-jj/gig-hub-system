package com.scxd.gig.notification.controller;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.notification.command.MessageReadCommand;
import com.scxd.gig.notification.command.query.MessageQueryCommand;
import com.scxd.gig.notification.command.query.TodoQueryCommand;
import com.scxd.gig.notification.dto.MessageDTO;
import com.scxd.gig.notification.dto.TodoDTO;
import com.scxd.gig.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通知与待办接口。
 * 各账号只读取本人的消息与待办；打开消息后仍需按当前权限重新读取业务详情。
 */
@Tag(name = "通知与待办", description = "本人站内消息、未读数、已读回执与待办查询")
@RestController
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @Operation(summary = "查询本人站内消息", description = "按消息类型、已读状态、业务单号与时间范围分页查询，按生成时间倒序")
    @PostMapping("/message/query")
    public Response<Page<MessageDTO>> queryMessages(@Valid @RequestBody Request<MessageQueryCommand> request) {
        return Response.success(notificationService.queryMessages(request));
    }

    @Operation(summary = "查询本人未读消息数")
    @GetMapping("/message/unread-count")
    public Response<Long> unreadCount() {
        return Response.success(notificationService.unreadCount());
    }

    @Operation(summary = "登记消息已读", description = "重复回执不改变首次已读时间，也不重复扣减未读数")
    @PostMapping("/message/read")
    public Response<String> read(@Valid @RequestBody MessageReadCommand command) {
        notificationService.read(command);
        return Response.success();
    }

    @Operation(summary = "查询本人待办", description = "按待办类型、状态、业务域、业务单号与时间范围分页查询，按生成时间倒序")
    @PostMapping("/todo/query")
    public Response<Page<TodoDTO>> queryTodos(@Valid @RequestBody Request<TodoQueryCommand> request) {
        return Response.success(notificationService.queryTodos(request));
    }
}
