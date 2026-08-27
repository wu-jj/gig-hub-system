package com.scxd.gig.security.authentication.user.infrastructure;


import com.scxd.gig.security.authentication.user.command.query.QueryUserCommand;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.util.SpecificationUtil;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 用户仓储接口
 * 
 * @author kevin
 */
@Repository
public interface UserRepository extends JpaRepository<UserInfo, Long>, JpaSpecificationExecutor<UserInfo> {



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

}