package com.scxd.gig.report.controller;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO;
import com.scxd.gig.report.dto.ReportExportDTO;
import com.scxd.gig.report.dto.ReportWorkshopDTO;
import com.scxd.gig.report.service.ReportAccessService;
import com.scxd.gig.report.service.ReportExportService;
import com.scxd.gig.report.service.ReportQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Web 统计及导出入口。仅通过下载接口返回二进制，业务失败沿用统一响应。 */
@RestController
@RequestMapping("/reports")
@RequiredArgsConstructor
@Tag(name = "统计看板与报表")
public class ReportController {
    private final ReportAccessService access;
    private final ReportQueryService reports;
    private final ReportExportService exports;

    @Operation(summary = "查询报表可选车间")
    @GetMapping("/workshops")
    public Response<List<ReportWorkshopDTO>> workshops() {
        return Response.success(access.workshops());
    }

    @Operation(summary = "按权限查询调试、维修或采购统计和同范围明细")
    @PostMapping("/query")
    public Response<ReportDTO> query(@Valid @RequestBody ReportQuery command) {
        return Response.success(reports.query(command));
    }

    @Operation(summary = "提交当前下钻范围的全部明细导出任务")
    @PostMapping("/exports")
    public Response<ReportExportDTO> create(@Valid @RequestBody ReportQuery command) {
        return Response.success(exports.create(command));
    }

    @Operation(summary = "查看本人导出任务的进度")
    @GetMapping("/exports/{id}")
    public Response<ReportExportDTO> status(@PathVariable String id) {
        return Response.success(exports.status(id));
    }

    @Operation(summary = "重新核验访问范围，下载本人生成的工作簿")
    @GetMapping("/exports/{id}/file")
    public ResponseEntity<byte[]> file(@PathVariable String id) {
        byte[] bytes = exports.download(id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=report-" + id + ".xlsx")
                .contentLength(bytes.length).body(bytes);
    }
}
