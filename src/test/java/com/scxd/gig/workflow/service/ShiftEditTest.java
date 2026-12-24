package com.scxd.gig.workflow.service;

import com.scxd.gig.application.config.GlobalControllerAdvice;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.support.InMemoryJpaTestConfig;
import com.scxd.gig.workflow.command.BatchShiftCommand;
import com.scxd.gig.workflow.controller.RosterController;
import com.scxd.gig.workflow.dto.ShiftDTO;
import com.scxd.gig.workflow.repository.ReportingLineRepository;
import com.scxd.gig.workflow.repository.RosterLockRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 在独立内存库核对班次写锁、旧窗口冲突及跨日日期，不读取业务库和线上账号。 */
@SpringJUnitConfig({InMemoryJpaTestConfig.class, RosterManagementService.class, RosterLockRepository.class})
class ShiftEditTest {
    @PersistenceContext private EntityManager entityManager;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private ShiftRepository shifts;
    @Autowired private RosterManagementService service;
    @MockitoBean private WorkshopRepository workshops;
    @MockitoBean private RosterService roster;
    @MockitoBean private ReportingLineRepository lines;
    @MockitoBean private CurrentOperatorService current;
    @MockitoBean private UserRepository users;
    @MockitoBean private AuditService audit;
    @MockitoBean private DeadlineService deadlines;

    private Long workshopId;

    @BeforeEach
    void prepareWorkshop() {
        Workshop workshop = new Workshop();
        workshop.setFactoryId(3L);
        workshop.setCode("B");
        workshop.setName("排班测试车间");
        new TransactionTemplate(transactions).executeWithoutResult(status -> entityManager.persist(workshop));
        workshopId = workshop.getId();
        var director = new OperatorContext(2L, "director", null, null, 3L, workshopId,
                Set.of(BizRole.WORKSHOP_DIRECTOR), "WEB", Set.of(100216L, 100217L));
        when(current.current()).thenReturn(director);
        when(roster.manages(director, workshopId)).thenReturn(true);
        when(workshops.findById(workshopId)).thenReturn(Optional.of(workshop));
        when(users.findById(2L)).thenReturn(Optional.of(employee(BizRole.WORKSHOP_DIRECTOR)));
        when(users.findById(4L)).thenReturn(Optional.of(employee(BizRole.REPAIRER)));
    }

    @Test
    @DisplayName("两窗口只改出勤不能覆盖新时间，旧请求返回 409，刷新后可以正常保存")
    void staleAttendanceCannotOverwriteStartTime() throws Exception {
        LocalDate date = LocalDate.of(2027, 2, 1);
        save(new ShiftDTO(null, 4L, workshopId, date, "DAY", date.atTime(9, 0), date.atTime(20, 0),
                2L, "REST", null, null));
        ShiftDTO left = open(date);
        ShiftDTO right = open(date);
        ShiftDTO saved = save(edit(left, 10, "REST", left.version()));
        assertThat(saved.version()).isNotBlank().isNotEqualTo(left.version());
        clearInvocations(audit, deadlines);

        var mvc = MockMvcBuilders.standaloneSetup(new RosterController(service))
                .setControllerAdvice(new GlobalControllerAdvice()).build();
        var stale = new BatchShiftCommand(List.of(edit(right, 9, "NORMAL", right.version())));
        mvc.perform(post("/workflow/shifts").contentType(MediaType.APPLICATION_JSON)
                        .content(Jackson2ObjectMapperBuilder.json().build().writeValueAsBytes(stale)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("该班次记录已更新，请刷新后再操作"));
        verifyNoInteractions(audit, deadlines);

        ShiftDTO fresh = open(date);
        assertThat(fresh).isEqualTo(saved);
        assertThat(fresh.startAt()).isEqualTo(date.atTime(10, 0));
        assertThat(fresh.attendanceStatus()).isEqualTo("REST");
        ShiftDTO adjusted = save(edit(fresh, 10, "NORMAL", fresh.version()));
        assertThat(open(date)).isEqualTo(adjusted);
        assertThat(adjusted.version()).isNotEqualTo(fresh.version());
    }

    @Test
    @DisplayName("两笔独立事务同时用相同原版本改班，只提交一次，另一笔冲突且不触发重复提醒")
    void concurrentUpdatesHaveOneWinner() throws Exception {
        LocalDate date = LocalDate.of(2027, 3, 2);
        ShiftDTO old = save(new ShiftDTO(null, 4L, workshopId, date, "DAY", date.atTime(9, 0),
                date.atTime(20, 0), 2L, "REST", null, null));
        clearInvocations(audit, deadlines);
        var start = new CyclicBarrier(2);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> trySave(start, edit(old, 10, "REST", old.version())));
            var second = workers.submit(() -> trySave(start, edit(old, 9, "NORMAL", old.version())));
            boolean firstSaved = first.get(10, TimeUnit.SECONDS);
            assertThat(second.get(10, TimeUnit.SECONDS)).isNotEqualTo(firstSaved);
            ShiftDTO winner = open(date);
            assertThat(winner.startAt().getHour()).isEqualTo(firstSaved ? 10 : 9);
            assertThat(winner.attendanceStatus()).isEqualTo(firstSaved ? "REST" : "NORMAL");
            verify(audit).record(any());
            verify(deadlines).shiftChanged(any(), eq(old));
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    @DisplayName("旧客户端未提交版本时拒绝整批写入，不新增同批复制的班次")
    void missingVersionRejectsWholeBatch() {
        LocalDate date = LocalDate.of(2027, 4, 5);
        ShiftDTO existing = save(new ShiftDTO(null, 4L, workshopId, date, "DAY", date.atTime(9, 0),
                date.atTime(20, 0), 2L, "REST", null, null));
        ShiftDTO copy = existing.nextWeek();
        assertThat(copy.version()).isNull();
        clearInvocations(audit, deadlines);
        assertThatThrownBy(() -> service.saveShifts(List.of(copy, edit(existing, 9, "NORMAL", null))))
                .isInstanceOf(BusinessConflictException.class);
        assertThat(service.shifts(workshopId, date, copy.shiftDate())).containsExactly(existing);
        verifyNoInteractions(audit, deadlines);
    }

    @ParameterizedTest
    @CsvSource({"2026-12-15,2026-12-16", "2026-11-30,2026-12-01", "2026-12-31,2027-01-01"})
    @DisplayName("跨日、跨月和跨年夜班保留同一条排班和起班日，改回当天后恢复实际结束日期")
    void nightShiftRoundTrip(LocalDate date, LocalDate nextDay) {
        ShiftDTO initial = save(new ShiftDTO(null, 4L, workshopId, date, "NIGHT", date.atTime(20, 0),
                date.atTime(23, 0), 2L, "NORMAL", null, null));
        save(new ShiftDTO(initial.id(), 4L, workshopId, date, "NIGHT", initial.startAt(),
                nextDay.atTime(8, 0), 2L, "NORMAL", null, initial.version()));
        ShiftDTO fresh = open(date);
        assertThat(fresh.id()).isEqualTo(initial.id());
        assertThat(fresh.shiftDate()).isEqualTo(date);
        assertThat(fresh.endAt()).isEqualTo(nextDay.atTime(8, 0));
        assertThat(shifts.active(workshopId, nextDay.atTime(7, 59))).hasSize(1);
        assertThat(shifts.active(workshopId, nextDay.atTime(8, 0))).isEmpty();
        save(new ShiftDTO(fresh.id(), 4L, workshopId, date, "NIGHT", fresh.startAt(),
                date.atTime(23, 0), 2L, "NORMAL", null, fresh.version()));
        assertThat(open(date).endAt()).isEqualTo(date.atTime(23, 0));
        assertThat(shifts.active(workshopId, nextDay.atTime(7, 59))).isEmpty();
    }

    private boolean trySave(CyclicBarrier start, ShiftDTO dto) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            save(dto);
            return true;
        } catch (BusinessConflictException conflict) {
            return false;
        }
    }

    private ShiftDTO edit(ShiftDTO row, int hour, String attendance, String version) {
        return new ShiftDTO(row.id(), row.employeeId(), workshopId, row.shiftDate(), row.shiftType(),
                row.startAt().withHour(hour), row.endAt(), row.dutyLeaderId(), attendance, null, version);
    }

    private ShiftDTO save(ShiftDTO row) {
        return service.saveShifts(List.of(row)).get(0);
    }

    private ShiftDTO open(LocalDate date) {
        return service.shifts(workshopId, date, date).get(0);
    }

    private UserInfo employee(BizRole role) {
        UserInfo person = new UserInfo();
        person.changeAuthority("100", "排班人员", 3L, workshopId, "BOTH");
        RoleInfo job = new RoleInfo();
        job.setRoleId(role.getRoleId());
        person.changeRoles(Set.of(job));
        return person;
    }
}
