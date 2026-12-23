package com.scxd.gig.util;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

public class SpecificationUtil {

    private SpecificationUtil() {
    }

    /** 主单快照中的下划线、百分号按字面值查找。 */
    public static String containsPattern(String value) {
        return "%" + value.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    /** 关键词命中任一列即可，整组再与车间、人员及其他筛选条件取交集。 */
    public static void addKeywordPredicate(List<Predicate> predicates, CriteriaBuilder builder, Root<?> root,
                                           String keyword, String... columns) {
        if (!StringUtils.hasText(keyword)) {
            return;
        }
        String pattern = containsPattern(keyword);
        List<Predicate> matches = new ArrayList<>();
        for (String column : columns) {
            matches.add(builder.like(root.get(column), pattern, '!'));
        }
        predicates.add(builder.or(matches.toArray(Predicate[]::new)));
    }

    public static <T> void addStringValuePredicate(List<Predicate> predicates, CriteriaBuilder builder, Root<T> root, String column, String value) {
        if (StringUtils.hasText(value)) {
            predicates.add(builder.equal(root.get(column), value));
        }
    }

    public static <T> void addBooleanValuePredicate(List<Predicate> predicates, CriteriaBuilder builder, Root<T> root, String column, Boolean value) {
        if (value != null) {
            predicates.add(builder.equal(root.get(column), value));
        }
    }

    public static <T> void addStringValueLikePredicate(List<Predicate> predicates, CriteriaBuilder builder, Root<T> root, String column, String value) {
        if (StringUtils.hasText(value)) {
            predicates.add(builder.like(root.get(column), "%" + value + "%"));
        }
    }

    public static <T> void addListValueInPredicate(List<Predicate> predicates, Root<T> root, String column, List<String> value) {
        if (!CollectionUtils.isEmpty(value)) {
            predicates.add(root.get(column).in(value));
        }
    }

    public static <T> void addListLongValueInPredicate(List<Predicate> predicates, Root<T> root, String column, List<Long> value) {
        if (!CollectionUtils.isEmpty(value)) {
            predicates.add(root.get(column).in(value));
        }
    }

    public static <T> void addListValueLikePredicates(List<Predicate> predicates, CriteriaBuilder builder, Root<T> root, String column, List<String> value) {
        if (!CollectionUtils.isEmpty(value)) {
            List<Predicate> or = new ArrayList<>();
            for (String brand : value) {
                or.add(builder.like(root.get(column), "%" + brand + "%"));
            }
            predicates.add(builder.or(or.toArray(new Predicate[0])));
        }
    }
}
