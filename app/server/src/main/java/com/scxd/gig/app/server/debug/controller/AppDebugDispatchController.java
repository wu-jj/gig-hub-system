package com.scxd.gig.app.server.debug.controller;

import com.scxd.gig.app.server.debug.dto.AppDebugDispatchRequest;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.debug.dto.DebugActionResult;
import com.scxd.gig.debug.service.DebugOrderService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** App 主任的新建调试单派发接口。 */
@RestController
@RequestMapping("/app/debug-orders")
@RequiredArgsConstructor
public class AppDebugDispatchController {

    private final DebugOrderService debugOrderService;

    @PostMapping("/dispatch")
    @Operation(summary = "确认四项必备条件并派发调试新单，其他物品选填")
    public Response<DebugActionResult> dispatch(@Valid @RequestBody AppDebugDispatchRequest request) {
        return Response.success(debugOrderService.createReady(request.toReadyOrder()));
    }
}
