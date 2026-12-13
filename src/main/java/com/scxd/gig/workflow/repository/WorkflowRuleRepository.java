package com.scxd.gig.workflow.repository;

import com.scxd.gig.workflow.entity.WorkflowRule;
import org.springframework.data.jpa.repository.JpaRepository;

/** 一个车间只保留一份当前规则，变更前后内容由统一操作流水保存。 */
public interface WorkflowRuleRepository extends JpaRepository<WorkflowRule, Long> {
}
