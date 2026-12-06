package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.felipejaber.argus.domain.agent.Department;
import com.felipejaber.argus.domain.review.ReviewReason;
import com.felipejaber.argus.presentation.dtos.AgentResponse.Person;

/**
 * Painel de observabilidade da curadoria. {@code months} traz os 12 meses do ano escolhido (volume e SLA de cada
 * mês); o resto respeita também o mês, se escolhido. Médias em dias corridos; nulas quando não há base.
 */
public record DashboardResponse(
        int slaDays,
        int year,
        Integer month,
        List<Integer> years,
        List<Person> reviewerOptions,
        Kpis kpis,
        List<MonthRow> months,
        List<ReviewerRow> reviewers,
        List<DepartmentRow> departments,
        List<ReasonRow> reasons,
        List<SlaAlert> slaAlerts
) {
    /**
     * {@code requests}: solicitações abertas no período · {@code approvalRate}: favoráveis (com ou sem
     * condicionantes) sobre as respondidas · {@code slaCompliance}: respondidas dentro do prazo sobre as respondidas.
     */
    public record Kpis(long requests, long approved, long approvedWithConditions, long vetoed, long open,
            Double approvalRate, Double avgResponseDays, Double slaCompliance, long slaBreaches, long openOverdue) {
    }

    public record MonthRow(int month, long requests, long approved, long approvedWithConditions, long vetoed,
            long open, Double avgResponseDays, long slaBreaches) {
    }

    public record ReviewerRow(UUID id, String name, long answered, long approved, long approvedWithConditions,
            long vetoed, Double avgResponseDays, long slaBreaches) {
    }

    public record DepartmentRow(Department department, long requests, long approved, long approvedWithConditions,
            long vetoed, long open) {
    }

    public record ReasonRow(ReviewReason reason, long count) {
    }

    /** Ticket fora do prazo: ainda aberto (atrasado) ou respondido depois do SLA. */
    public record SlaAlert(Long ticketId, String agent, String owner, String reviewer, Instant openedAt, Instant dueAt,
            Instant answeredAt, boolean open, double daysLate) {
    }
}
