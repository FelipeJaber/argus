package com.felipejaber.argus.application.dashboard;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.review.SlaPolicy;
import com.felipejaber.argus.domain.agent.Department;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.exception.BusinessException.Kind;
import com.felipejaber.argus.domain.review.ReviewReason;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.domain.review.TicketDecision;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.ReviewTicketRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.felipejaber.argus.presentation.dtos.AgentResponse.Person;
import com.felipejaber.argus.presentation.dtos.DashboardResponse;
import com.felipejaber.argus.presentation.dtos.DashboardResponse.DepartmentRow;
import com.felipejaber.argus.presentation.dtos.DashboardResponse.Kpis;
import com.felipejaber.argus.presentation.dtos.DashboardResponse.MonthRow;
import com.felipejaber.argus.presentation.dtos.DashboardResponse.ReasonRow;
import com.felipejaber.argus.presentation.dtos.DashboardResponse.ReviewerRow;
import com.felipejaber.argus.presentation.dtos.DashboardResponse.SlaAlert;

import lombok.RequiredArgsConstructor;

/**
 * Indicadores da curadoria por ano e mês: volume de solicitações, decisões, tempo de resposta e SLA. Os tickets do
 * ano são poucos (centenas): são carregados de uma vez e agregados em memória, igual em H2 e PostgreSQL.
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    /** Os meses e anos são os do calendário da empresa. */
    public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final int MAX_ALERTS = 12;

    private final ReviewTicketRepository tickets;
    private final UserRepository users;
    private final SlaPolicy sla;
    private final Clock clock;

    /**
     * @param status {@code OPEN} (em revisão) ou uma decisão ({@code APPROVED}, {@code APPROVED_WITH_CONDITIONS},
     *               {@code VETOED}); nulo = todos
     */
    @Transactional(readOnly = true)
    public DashboardResponse build(Integer yearParam, Integer month, UUID reviewerId, Department department,
            String status) {
        Instant now = clock.instant();
        int currentYear = LocalDate.ofInstant(now, ZONE).getYear();
        int year = yearParam == null ? currentYear : yearParam;
        if (month != null && (month < 1 || month > 12)) {
            throw new BusinessException(Kind.BAD_REQUEST, "INVALID_MONTH", "Mês inválido: use de 1 a 12.");
        }
        Predicate<ReviewTicket> filter = filter(reviewerId, department, status);

        Instant from = LocalDate.of(year, 1, 1).atStartOfDay(ZONE).toInstant();
        Instant to = LocalDate.of(year + 1, 1, 1).atStartOfDay(ZONE).toInstant();
        List<ReviewTicket> yearTickets = tickets.findByOpenedAtGreaterThanEqualAndOpenedAtLessThan(from, to).stream()
                .filter(filter)
                .toList();
        List<ReviewTicket> selected = month == null ? yearTickets
                : yearTickets.stream().filter(t -> monthOf(t) == month).toList();

        List<MonthRow> months = IntStream.rangeClosed(1, 12)
                .mapToObj(m -> monthRow(m, yearTickets.stream().filter(t -> monthOf(t) == m).toList(), now))
                .toList();

        int firstYear = tickets.findFirstOpenedAt().map(i -> LocalDate.ofInstant(i, ZONE).getYear())
                .orElse(currentYear);
        List<Integer> years = IntStream.rangeClosed(Math.min(firstYear, year), Math.max(currentYear, year))
                .boxed().sorted(Comparator.reverseOrder()).toList();
        List<Person> reviewerOptions = users.findByRoleOrderByNameAsc(Role.REVIEWER).stream().map(Person::of).toList();

        return new DashboardResponse(sla.days(), year, month, years, reviewerOptions, kpis(selected, now), months,
                reviewers(selected), departments(selected), reasons(selected), alerts(selected, now));
    }

    private static Predicate<ReviewTicket> filter(UUID reviewerId, Department department, String status) {
        Predicate<ReviewTicket> filter = t -> true;
        if (reviewerId != null) {
            filter = filter.and(t -> t.getReviewer() != null && t.getReviewer().getId().equals(reviewerId));
        }
        if (department != null) {
            filter = filter.and(t -> t.getAgent().getDepartment() == department);
        }
        if (status != null && !status.isBlank()) {
            String value = status.trim().toUpperCase(Locale.ROOT);
            if ("OPEN".equals(value)) {
                filter = filter.and(ReviewTicket::isOpen);
            } else {
                TicketDecision decision = decision(value);
                filter = filter.and(t -> t.getDecision() == decision);
            }
        }
        return filter;
    }

    private static TicketDecision decision(String value) {
        try {
            return TicketDecision.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(Kind.BAD_REQUEST, "INVALID_STATUS",
                    "Status inválido: use OPEN, APPROVED, APPROVED_WITH_CONDITIONS ou VETOED.");
        }
    }

    private static Kpis kpis(List<ReviewTicket> list, Instant now) {
        long approved = count(list, TicketDecision.APPROVED);
        long conditions = count(list, TicketDecision.APPROVED_WITH_CONDITIONS);
        long vetoed = count(list, TicketDecision.VETOED);
        long answered = approved + conditions + vetoed;
        long open = list.size() - answered;
        long answeredLate = list.stream().filter(t -> !t.isOpen() && t.isSlaBreached(now)).count();
        long openOverdue = list.stream().filter(t -> t.isOpen() && t.isSlaBreached(now)).count();
        return new Kpis(list.size(), approved, conditions, vetoed, open,
                ratio(approved + conditions, answered), avgResponseDays(list),
                ratio(answered - answeredLate, answered), answeredLate + openOverdue, openOverdue);
    }

    private static MonthRow monthRow(int month, List<ReviewTicket> list, Instant now) {
        return new MonthRow(month, list.size(), count(list, TicketDecision.APPROVED),
                count(list, TicketDecision.APPROVED_WITH_CONDITIONS), count(list, TicketDecision.VETOED),
                list.stream().filter(ReviewTicket::isOpen).count(), avgResponseDays(list),
                list.stream().filter(t -> t.isSlaBreached(now)).count());
    }

    private static List<ReviewerRow> reviewers(List<ReviewTicket> list) {
        Map<UUID, List<ReviewTicket>> byReviewer = new LinkedHashMap<>();
        Map<UUID, User> people = new LinkedHashMap<>();
        list.stream().filter(t -> !t.isOpen()).forEach(t -> {
            byReviewer.computeIfAbsent(t.getReviewer().getId(), id -> new ArrayList<>()).add(t);
            people.putIfAbsent(t.getReviewer().getId(), t.getReviewer());
        });
        return byReviewer.entrySet().stream()
                .map(e -> new ReviewerRow(e.getKey(), people.get(e.getKey()).getName(), e.getValue().size(),
                        count(e.getValue(), TicketDecision.APPROVED),
                        count(e.getValue(), TicketDecision.APPROVED_WITH_CONDITIONS),
                        count(e.getValue(), TicketDecision.VETOED), avgResponseDays(e.getValue()),
                        e.getValue().stream().filter(t -> t.isSlaBreached(t.getAnsweredAt())).count()))
                .sorted(Comparator.comparingLong(ReviewerRow::answered).reversed())
                .toList();
    }

    private static List<DepartmentRow> departments(List<ReviewTicket> list) {
        Map<Department, List<ReviewTicket>> byDepartment = new EnumMap<>(Department.class);
        list.forEach(t -> byDepartment.computeIfAbsent(t.getAgent().getDepartment(), d -> new ArrayList<>()).add(t));
        return byDepartment.entrySet().stream()
                .map(e -> new DepartmentRow(e.getKey(), e.getValue().size(),
                        count(e.getValue(), TicketDecision.APPROVED),
                        count(e.getValue(), TicketDecision.APPROVED_WITH_CONDITIONS),
                        count(e.getValue(), TicketDecision.VETOED),
                        e.getValue().stream().filter(ReviewTicket::isOpen).count()))
                .sorted(Comparator.comparingLong(DepartmentRow::requests).reversed())
                .toList();
    }

    private static List<ReasonRow> reasons(List<ReviewTicket> list) {
        Map<ReviewReason, Long> counts = new EnumMap<>(ReviewReason.class);
        list.forEach(t -> t.getReasons().forEach(r -> counts.merge(r, 1L, Long::sum)));
        return counts.entrySet().stream()
                .map(e -> new ReasonRow(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingLong(ReasonRow::count).reversed())
                .toList();
    }

    private static List<SlaAlert> alerts(List<ReviewTicket> list, Instant now) {
        return list.stream()
                .filter(t -> t.isSlaBreached(now))
                .map(t -> new SlaAlert(t.getId(), t.getAgent().getName(), t.getAgent().getOwner().getName(),
                        t.getReviewer() == null ? null : t.getReviewer().getName(), t.getOpenedAt(), t.getDueAt(),
                        t.getAnsweredAt(), t.isOpen(),
                        days(Duration.between(t.getDueAt(), t.isOpen() ? now : t.getAnsweredAt()))))
                .sorted(Comparator.comparing(SlaAlert::open).reversed()
                        .thenComparing(Comparator.comparingDouble(SlaAlert::daysLate).reversed()))
                .limit(MAX_ALERTS)
                .toList();
    }

    private int monthOf(ReviewTicket t) {
        return t.getOpenedAt().atZone(ZONE).getMonthValue();
    }

    private static long count(List<ReviewTicket> list, TicketDecision decision) {
        return list.stream().filter(t -> t.getDecision() == decision).count();
    }

    private static Double avgResponseDays(List<ReviewTicket> list) {
        OptionalDouble avg = list.stream().filter(t -> !t.isOpen())
                .mapToDouble(t -> days(Duration.between(t.getOpenedAt(), t.getAnsweredAt())))
                .average();
        return avg.isPresent() ? round(avg.getAsDouble()) : null;
    }

    private static Double ratio(long part, long total) {
        return total == 0 ? null : round(100.0 * part / total);
    }

    private static double days(Duration duration) {
        return round(duration.toMinutes() / 1440.0);
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
