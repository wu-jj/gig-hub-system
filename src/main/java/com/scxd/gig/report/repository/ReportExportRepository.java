package com.scxd.gig.report.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.report.entity.ReportExportJob;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/**
 * 导出任务跨节点共享。工作簿按二进制保存，读取和重试下载均不延长原有的有效期。
 */
@Repository
@RequiredArgsConstructor
public class ReportExportRepository {
    private static final String JOB = "gig:report:job:";
    private static final String FILE = "gig:report:file:";
    private final StringRedisTemplate redis;

    /** 只有在文件完整写入之后，才能把进度改为可下载。 */
    public void save(ReportExportJob job) {
        redis.opsForValue().set(JOB + job.progress().id(), JsonUtil.writeAsString(job), remaining(job));
    }

    public Optional<ReportExportJob> find(String id) {
        String stored = redis.opsForValue().get(JOB + id);
        if (stored == null) return Optional.empty();
        try {
            return Optional.of(JsonUtil.readType(stored, ReportExportJob.class));
        } catch (JsonProcessingException ex) {
            throw new ServiceException("读取报表生成进度失败，请重新导出");
        }
    }

    public void saveFile(ReportExportJob job, byte[] bytes) {
        byte[] key = fileKey(job.progress().id());
        long millis = remaining(job).toMillis();
        Boolean saved = redis.execute((RedisCallback<Boolean>) connection ->
                connection.stringCommands().pSetEx(key, millis, bytes));
        if (!Boolean.TRUE.equals(saved)) throw new ServiceException("保存报表文件失败");
    }

    public Optional<byte[]> file(String id) {
        byte[] bytes = redis.execute((RedisCallback<byte[]>) connection -> connection.stringCommands().get(fileKey(id)));
        return Optional.ofNullable(bytes);
    }

    private byte[] fileKey(String id) {
        return (FILE + id).getBytes(StandardCharsets.UTF_8);
    }

    private Duration remaining(ReportExportJob job) {
        Duration duration = Duration.between(TimeUtil.now(), job.progress().expiresAt());
        if (duration.toMillis() <= 0) throw new ServiceException("报表已过期，请重新导出");
        return duration;
    }
}
