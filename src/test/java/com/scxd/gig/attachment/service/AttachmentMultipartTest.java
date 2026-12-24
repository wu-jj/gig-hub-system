package com.scxd.gig.attachment.service;

import com.scxd.gig.application.config.GlobalControllerAdvice;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.controller.AttachmentController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.embedded.EmbeddedWebServerFactoryCustomizerAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.MultipartAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.ServletWebServerFactoryAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 用项目自带的 Tomcat 解析真实 multipart 请求。MockMvc 会跳过分段上限，无法重现到岗补拍失败。
 * 只加载上传控制器及 Web 容器，不连接数据库、会话服务或对象存储。
 */
@SpringBootTest(classes = AttachmentMultipartTest.UploadContext.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.address=127.0.0.1")
class AttachmentMultipartTest {

    @Configuration(proxyBeanMethods = false)
    @Import({AttachmentController.class, GlobalControllerAdvice.class})
    @ImportAutoConfiguration({ServletWebServerFactoryAutoConfiguration.class,
            EmbeddedWebServerFactoryCustomizerAutoConfiguration.class, DispatcherServletAutoConfiguration.class,
            MultipartAutoConfiguration.class, WebMvcAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class,
            JacksonAutoConfiguration.class})
    static class UploadContext {
    }

    @Autowired private TestRestTemplate http;
    @MockitoBean private AttachmentService service;
    @MockitoBean private AttachmentPreviewService previews;

    @Test
    void 到岗补拍的十个表单项和文件均可到达控制器() {
        var result = http.postForEntity("/attachment/upload", supplement(), String.class);
        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(service).upload(eq(new AttachmentUploadCommand("REPAIR", "WO-1", "SUPPLEMENT", 1, 2, null,
                "M1", "2026-12-24T21:10:41", "AT-1", "abc", "record-2")), any());
    }

    @Test
    void 拒绝超出附件接口字段总数的请求并明确提示保留原图() {
        var request = supplement();
        request.add("extra1", "1");
        request.add("extra2", "2");
        var result = http.postForEntity("/attachment/upload", request, String.class);
        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(result.getBody()).contains("保留原图重试");
        verifyNoInteractions(service);
    }

    private MultiValueMap<String, Object> supplement() {
        MultiValueMap<String, Object> request = new LinkedMultiValueMap<>();
        request.add("bizType", "REPAIR");
        request.add("bizNo", "WO-1");
        request.add("stage", "SUPPLEMENT");
        request.add("roundNo", "1");
        request.add("dispatchNo", "2");
        request.add("machineCode", "M1");
        request.add("shotAt", "2026-12-24T21:10:41");
        request.add("relatedOriginalNo", "AT-1");
        request.add("supplementReason", "abc");
        request.add("clientRecordId", "record-2");
        request.add("file", new ByteArrayResource(new byte[]{1}) {
            @Override
            public String getFilename() {
                return "arrival.jpg";
            }
        });
        return request;
    }
}
