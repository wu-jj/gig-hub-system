package com.scxd.gig.debug.repository;

import com.scxd.gig.debug.entity.DebugFeedback;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 现场准备不足反馈仓储。
 * 反馈内容不可修改：只提供查询、新增与处理信息的一次性追加。
 */
public interface DebugFeedbackRepository extends JpaRepository<DebugFeedback, Long> {

    Optional<DebugFeedback> findByFeedbackNo(String feedbackNo);

    List<DebugFeedback> findByOrderNoOrderByFeedbackAtAscIdAsc(String orderNo);

    List<DebugFeedback> findByOrderNoAndHandledFalseOrderByFeedbackAtAscIdAsc(String orderNo);
}
