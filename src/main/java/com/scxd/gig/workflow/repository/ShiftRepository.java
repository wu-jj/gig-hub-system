package com.scxd.gig.workflow.repository;

import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 使用与维修业务相同的 JPA 时间绑定，避免 SQL DATE() 按服务器时区切断夜班。 */
public interface ShiftRepository extends JpaRepository<EmployeeShiftSchedule, Long> {
    List<EmployeeShiftSchedule> findByWorkshopIdAndShiftDateBetweenOrderByStartAtAscIdAsc(
            Long workshopId, LocalDate from, LocalDate to);

    @Query("""
            select s from EmployeeShiftSchedule s where s.workshopId = :workshopId
            and (s.employeeId = :employeeId or s.substituteId = :employeeId)
            and s.endAt > :now order by s.startAt, s.id
            """)
    List<EmployeeShiftSchedule> future(Long employeeId, Long workshopId, LocalDateTime now);

    @Query("""
            select s from EmployeeShiftSchedule s where s.workshopId = :workshopId
            and s.startAt <= :now and s.endAt > :now order by s.startAt desc, s.id
            """)
    List<EmployeeShiftSchedule> active(Long workshopId, LocalDateTime now);

    @Query("""
            select s from EmployeeShiftSchedule s
            where (s.employeeId in :people or s.substituteId in :people)
            and s.startAt < :end and s.endAt > :start
            """)
    List<EmployeeShiftSchedule> overlapping(List<Long> people, LocalDateTime start, LocalDateTime end);
}
