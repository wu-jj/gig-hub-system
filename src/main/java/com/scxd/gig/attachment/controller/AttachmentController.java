package com.scxd.gig.attachment.controller;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.dto.AttachmentContent;
import com.scxd.gig.attachment.dto.AttachmentDTO;
import com.scxd.gig.attachment.service.AttachmentPreviewService;
import com.scxd.gig.attachment.service.AttachmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 附件与照片接口。
 * 上传需 URI 权限 100401，读取需 100402；两类动作都按业务单据所属车间做隔离。
 */
@Tag(name = "附件与照片", description = "MinIO 上传、授权读取与追加补拍，已确认附件不可覆盖或删除")
@RestController
@RequestMapping("/attachment")
@RequiredArgsConstructor
public class AttachmentController {

    private final AttachmentService attachmentService;
    private final AttachmentPreviewService previewService;

    @Operation(summary = "上传附件", description = "上传成功且服务器确认后才算有效凭证；补拍必须关联原照并填写原因")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Response<AttachmentDTO> upload(@RequestParam String bizType,
                                           @RequestParam String bizNo,
                                           @RequestParam String stage,
                                           @RequestParam(required = false) Integer roundNo,
                                           @RequestParam(required = false) Integer dispatchNo,
                                           @RequestParam(required = false) Integer purchaseVersion,
                                           @RequestParam(required = false) String machineCode,
                                           @RequestParam String shotAt,
                                           @RequestParam(required = false) String relatedOriginalNo,
                                           @RequestParam(required = false) String supplementReason,
                                           @RequestParam(required = false) String clientRecordId,
                                           @RequestPart("file") MultipartFile file) {
        AttachmentUploadCommand command = new AttachmentUploadCommand(bizType, bizNo, stage, roundNo, dispatchNo,
                purchaseVersion, machineCode, shotAt, relatedOriginalNo, supplementReason, clientRecordId);
        return Response.success(attachmentService.upload(command, file));
    }

    @Operation(summary = "查询业务附件列表", description = "按业务类型、业务单号、阶段与轮次查询已确认附件")
    @GetMapping("/list")
    public Response<List<AttachmentDTO>> list(@RequestParam String bizType,
                                              @RequestParam String bizNo,
                                              @RequestParam(required = false) String stage,
                                              @RequestParam(required = false) Integer roundNo) {
        return Response.success(attachmentService.list(bizType, bizNo, stage, roundNo));
    }

    @Operation(summary = "获取限时下载链接", description = "水印图未生成时返回原图链接")
    @GetMapping("/{attachmentNo}/url")
    public Response<String> downloadUrl(@PathVariable String attachmentNo) {
        return Response.success(attachmentService.downloadUrl(attachmentNo));
    }

    @Operation(summary = "读取附件内容", description = "默认读取原凭证。preview=true 获取缩略图，同时指定 large=true 获取放大预览")
    @GetMapping("/{attachmentNo}/content")
    public ResponseEntity<InputStreamResource> content(@PathVariable String attachmentNo,
                                                       @RequestParam(defaultValue = "false") boolean preview,
                                                       @RequestParam(defaultValue = "false") boolean large) {
        long start = System.nanoTime();
        AttachmentContent content = preview ? previewService.preview(attachmentNo, large)
                : attachmentService.content(attachmentNo);
        HttpHeaders headers = new HttpHeaders();
        // 浏览器可分辨响应准备与网络传输时间。原图为流式响应，这里只计到打开对象流。
        headers.set("Server-Timing", "prepare;dur=" + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        headers.setCacheControl("private, no-store");
        headers.setContentType(StringUtils.hasText(content.contentType())
                ? MediaType.parseMediaType(content.contentType())
                : MediaType.APPLICATION_OCTET_STREAM);
        if (content.size() > 0) {
            headers.setContentLength(content.size());
        }
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(content.fileName(), StandardCharsets.UTF_8)
                .build());
        return new ResponseEntity<>(new InputStreamResource(content.stream()), headers, HttpStatus.OK);
    }
}
