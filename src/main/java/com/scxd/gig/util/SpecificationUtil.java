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
