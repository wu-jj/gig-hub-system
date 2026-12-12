package com.scxd.gig.workflow.service;

import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.repository.DeadlineRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 补扫已到期的站内提醒和领导转交，服务重启后仍从数据库继续。
 * 单条失败只记重试次数，优先办理其他未尝试的任务。
 */
@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(name = "gig.workflow.scheduling-enabled", matchIfMissing = true)
public class DeadlineScheduler {

    private final DeadlineRepository tasks;
    private final DeadlineExecutor executor;

    @Scheduled(fixedDelayString = "${gig.workflow.scan-delay-ms:15000}")
    public void scan() {
        for (DeadlineRepository.Due item : tasks.due(TimeUtil.now(), PageRequest.of(0, 100))) {
            try {
                executor.execute(item.getId(), item.getBizNo(), TimeUtil.now());
            } catch (RuntimeException ex) {
                log.error("维修流程时限办理失败，任务编号={}，单号={}", item.getId(), item.getBizNo(), ex);
                executor.failed(item.getId());
            }
        }
    }
}
