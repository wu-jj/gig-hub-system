package com.scxd.gig.workflow.repository;

import com.scxd.gig.workflow.entity.ReportingLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** 上级关系按车间隔离，临时代理优先级在服务层确定。 */
public interface ReportingLineRepository extends JpaRepository<ReportingLine, Long> {
    List<ReportingLine> findByWorkshopIdOrderByIdDesc(Long workshopId);
    List<ReportingLine> findByLeaderIdAndStatus(Long leaderId, String status);
}
