package com.scxd.gig.debug.repository;

import com.scxd.gig.debug.entity.DebugOrder;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DebugSnapshotFilterTest {

    @Mock private CriteriaBuilder builder;
    @Mock private Root<DebugOrder> order;
    @Mock private Path<String> model;
    @Mock private Path<String> processName;
    @Mock private Path<String> machineCode;
    @Mock private Path<String> machineName;

    @Test
    @DisplayName("空条件保留已有范围，不访问产品或机台快照")
    void blankFiltersLeaveScopeUntouched() {
        Predicate scope = mock(Predicate.class);
        List<Predicate> filters = new ArrayList<>(List.of(scope));
        DebugSnapshotFilter.add(filters, builder, order, null, " ", "");
        assertThat(filters).containsExactly(scope);
        verifyNoInteractions(builder, order);
    }

    @Test
    @DisplayName("产品工序和机台取交集，机台编号名称取并集，通配符按字面值处理")
    void combinesEscapedSnapshotPredicates() {
        Predicate product = mock(Predicate.class);
        Predicate process = mock(Predicate.class);
        Predicate code = mock(Predicate.class);
        Predicate name = mock(Predicate.class);
        Predicate machine = mock(Predicate.class);
        when(order.<String>get("productModel")).thenReturn(model);
        when(order.<String>get("processName")).thenReturn(processName);
        when(order.<String>get("machineCode")).thenReturn(machineCode);
        when(order.<String>get("machineName")).thenReturn(machineName);
        when(builder.like(model, "%P!_1%", '!')).thenReturn(product);
        when(builder.like(processName, "%车削!%%", '!')).thenReturn(process);
        when(builder.like(machineCode, "%M!!1%", '!')).thenReturn(code);
        when(builder.like(machineName, "%M!!1%", '!')).thenReturn(name);
        when(builder.or(code, name)).thenReturn(machine);

        List<Predicate> filters = new ArrayList<>();
        DebugSnapshotFilter.add(filters, builder, order, " P_1 ", "车削%", " M!1");
        assertThat(filters).containsExactlyInAnyOrder(product, process, machine);
    }
}
