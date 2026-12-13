package com.scxd.gig.application.query;

import com.scxd.gig.debug.command.query.DebugQueryCommand;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.repair.command.query.RepairQueryCommand;
import com.scxd.gig.repair.command.query.RepairQueryCommand.PersonalScope;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkerOrderSpecificationTest {

    @Test
    @SuppressWarnings("unchecked")
    void assignedDebugQueryCombinesWorkshopAssigneeAndStatus() {
        var repository = mock(DebugOrderRepository.class, CALLS_REAL_METHODS);
        Root<DebugOrder> root = mock(Root.class);
        var builder = mock(CriteriaBuilder.class);
        Path<Object> status = mock(Path.class);
        Path<Object> workshop = mock(Path.class);
        Path<Object> assignee = mock(Path.class);
        when(root.get("status")).thenReturn(status);
        when(root.get("workshopId")).thenReturn(workshop);
        when(root.get("currentAssigneeId")).thenReturn(assignee);
        var command = new DebugQueryCommand("DEBUGGING", null, null, null, null, null,
                null, null, null, null, null, null, true, null, null, null);

        repository.toSpecification(3L, 8L, command).toPredicate(root, null, builder);

        verify(builder).equal(workshop, 3L);
        verify(builder).equal(assignee, 8L);
        verify(builder).equal(status, DebugOrderStatus.DEBUGGING);
        verify(builder).notEqual(status, DebugOrderStatus.WAIT_ACCEPT);
    }

    @Test
    @SuppressWarnings("unchecked")
    void assignedRepairQueryExcludesInboxEvenWithoutASelectedStatus() {
        var repository = mock(RepairOrderRepository.class, CALLS_REAL_METHODS);
        Root<RepairOrder> root = mock(Root.class);
        var builder = mock(CriteriaBuilder.class);
        Path<Object> status = mock(Path.class);
        Path<Object> workshop = mock(Path.class);
        Path<Object> assignee = mock(Path.class);
        when(root.get("status")).thenReturn(status);
        when(root.get("workshopId")).thenReturn(workshop);
        when(root.get("assigneeId")).thenReturn(assignee);
        var command = new RepairQueryCommand(null, null, null, null, null,
                null, null, null, null, null, true, null);

        repository.toSpecification(3L, 8L, command).toPredicate(root, null, builder);

        verify(builder).equal(workshop, 3L);
        verify(builder).equal(assignee, 8L);
        verify(builder).notEqual(status, RepairOrderStatus.WAIT_ACCEPT);
    }

    @ParameterizedTest
    @CsvSource({"INBOX,PENDING", "ASSIGNED,ACTIVE"})
    @SuppressWarnings("unchecked")
    void personalRepairListCombinesMainAndOwnHelperReceipt(PersonalScope scope, String receipt) {
        var repository = mock(RepairOrderRepository.class, CALLS_REAL_METHODS);
        Root<RepairOrder> root = mock(Root.class);
        CriteriaQuery<RepairOrder> query = mock(CriteriaQuery.class);
        Subquery<Long> helpers = mock(Subquery.class);
        Root<RepairAssignment> item = mock(Root.class);
        var builder = mock(CriteriaBuilder.class);
        Path<Object> assignee = mock(Path.class);
        Path<Object> employee = mock(Path.class);
        Path<Object> role = mock(Path.class);
        Path<Object> status = mock(Path.class);
        Path<Object> orderStatus = mock(Path.class);
        when(root.get("assigneeId")).thenReturn(assignee);
        when(root.get("status")).thenReturn(orderStatus);
        when(query.subquery(Long.class)).thenReturn(helpers);
        when(helpers.from(RepairAssignment.class)).thenReturn(item);
        when(helpers.select(item.get("id"))).thenReturn(helpers);
        when(item.get("employeeId")).thenReturn(employee);
        when(item.get("participantRole")).thenReturn(role);
        when(item.get("status")).thenReturn(status);
        var helperMatch = mock(Predicate.class);
        when(builder.exists(helpers)).thenReturn(helperMatch);
        var command = new RepairQueryCommand(null, null, null, null, null, null,
                null, null, null, null, null, scope);

        repository.toSpecification(null, null, command, 8L).toPredicate(root, query, builder);

        verify(builder).equal(assignee, 8L);
        verify(builder).equal(employee, 8L);
        verify(builder).equal(role, "HELPER");
        verify(builder).equal(status, receipt);
        if (scope == PersonalScope.INBOX) {
            verify(builder).equal(orderStatus, RepairOrderStatus.WAIT_ACCEPT);
        } else {
            verify(builder).notEqual(orderStatus, RepairOrderStatus.WAIT_ACCEPT);
        }
        verify(builder).or(null, helperMatch);
    }
}
