package com.scxd.gig.security.authentication.user.infrastructure;


import com.scxd.gig.security.authentication.user.command.query.QueryUserCommand;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.util.SpecificationUtil;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 用户仓储接口
 * 
 * @author kevin
 */
@Repository
public interface UserRepository extends JpaRepository<UserInfo, Long>, JpaSpecificationExecutor<UserInfo> {

    /** 读取待邀请人员的最新组织归属，并与账号维护串行，避免调岗时漏撤旧邀请。 */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select u from UserInfo u where u.id = :id")
    Optional<UserInfo> lockForAssignment(Long id);



    default Specification<UserInfo> toSpecification(QueryUserCommand command) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (null != command) {
                SpecificationUtil.addStringValueLikePredicate(predicates, builder, root, "username", command.getUsername());
                SpecificationUtil.addStringValueLikePredicate(predicates, builder, root, "email", command.getEmail());
                SpecificationUtil.addStringValuePredicate(predicates, builder, root, "nickname", command.getNickname());
                query.where(predicates.toArray(new Predicate[0]));
            }
            return query.getRestriction();
        };
    }

    Optional<UserInfo> findUserInfoByUsername(String username);

    boolean existsByUsernameAndDeletedFalse(String username);

    boolean existsByEmailAndDeletedFalse(String email);

    /**
     * 工号在工厂范围内唯一，用于账号授权时的重复校验。
     */
    Optional<UserInfo> findByEmployeeNo(String employeeNo);

    /**
     * 按车间与角色查询启用中的派工候选。
     * 只返回未软删除且启用的账号，停用账号不进入候选集。
     */
    @Query("""
            select distinct u from UserInfo u join u.roles r
            where (u.deleted is null or u.deleted = false)
              and u.enabled = true
              and u.workshopId = :workshopId
              and r.roleId in :roleIds
            order by u.id asc
            """)
    List<UserInfo> findEnabledByWorkshopAndRoleIds(@Param("workshopId") Long workshopId,
                                                   @Param("roleIds") Collection<Integer> roleIds);

    /**
     * 全厂范围查询启用中的候选，仅超级管理员可用。
     */
    @Query("""
            select distinct u from UserInfo u join u.roles r
            where (u.deleted is null or u.deleted = false)
              and u.enabled = true
              and r.roleId in :roleIds
            order by u.id asc
            """)
    List<UserInfo> findEnabledByRoleIds(@Param("roleIds") Collection<Integer> roleIds);

}
