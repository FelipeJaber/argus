package com.felipejaber.argus;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.jayway.jsonpath.JsonPath;

/**
 * Painel de observabilidade: volume, decisões, tempo de resposta e SLA de 5 dias, com filtros por período, revisor,
 * departamento e status. Cenário (março de 2026):
 * <ul>
 *   <li>#1 RH, favorável pela Ana em 1 dia;</li>
 *   <li>#2 RH, vetado pelo Bruno em 7 dias (fora do SLA);</li>
 *   <li>#3 Financeiro, favorável com condicionantes pela Ana em 2 dias;</li>
 *   <li>#4 RH, aberto no dia 7 e ainda sem resposta 6 dias depois (atrasado 1 dia).</li>
 * </ul>
 */
public class DashboardIntegrationTest extends IntegrationTestBase {

    private String user;
    private String ana;
    private User brunoUser;
    private String admin;

    @BeforeEach
    void setUp() throws Exception {
        clock.set(Instant.parse("2026-03-10T12:00:00Z"));
        User dona = createUser("Dona", Role.USER);
        User anaUser = createUser("Ana", Role.REVIEWER);
        brunoUser = createUser("Bruno", Role.REVIEWER);
        User ada = createUser("Ada", Role.ADMIN);
        user = bearerFor(dona);
        ana = bearerFor(anaUser);

        String model = registeredModel(ana, "OpenAI", "GPT-5");
        Integer t1 = ticket(sendAgent(user, "Um", "HR", model));
        Integer t2 = ticket(sendAgent(user, "Dois", "HR", model));
        Integer t3 = ticket(sendAgent(user, "Três", "FINANCE", model));

        clock.advance(Duration.ofDays(1));
        answer(ana, t1, "APPROVED", null, null, false).andExpect(status().isOk());
        clock.advance(Duration.ofDays(1));
        answer(ana, t3, "APPROVED_WITH_CONDITIONS", null, "Só dados internos.", false).andExpect(status().isOk());
        clock.advance(Duration.ofDays(5));
        // A sessão de login dura 7 dias no relógio do teste: quem age depois entra de novo.
        answer(bearerFor(brunoUser), t2, "VETOED", "Sem limites de uso.", null, true).andExpect(status().isOk());
        ticket(sendAgent(bearerFor(dona), "Quatro", "HR", model));
        clock.advance(Duration.ofDays(6));
        user = bearerFor(dona);
        ana = bearerFor(anaUser);
        admin = bearerFor(ada);
    }

    @Test
    void shouldSummarizeVolumeDecisionsAndSla() throws Exception {
        dashboard(ana, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slaDays").value(5))
                .andExpect(jsonPath("$.year").value(2026))
                .andExpect(jsonPath("$.years[0]").value(2026))
                .andExpect(jsonPath("$.reviewerOptions.length()").value(2))
                .andExpect(jsonPath("$.kpis.requests").value(4))
                .andExpect(jsonPath("$.kpis.approved").value(1))
                .andExpect(jsonPath("$.kpis.approvedWithConditions").value(1))
                .andExpect(jsonPath("$.kpis.vetoed").value(1))
                .andExpect(jsonPath("$.kpis.open").value(1))
                .andExpect(jsonPath("$.kpis.approvalRate").value(66.7))
                .andExpect(jsonPath("$.kpis.avgResponseDays").value(3.3))
                .andExpect(jsonPath("$.kpis.slaCompliance").value(66.7))
                .andExpect(jsonPath("$.kpis.slaBreaches").value(2))
                .andExpect(jsonPath("$.kpis.openOverdue").value(1))
                // Os 12 meses do ano; tudo aconteceu em março.
                .andExpect(jsonPath("$.months.length()").value(12))
                .andExpect(jsonPath("$.months[2].requests").value(4))
                .andExpect(jsonPath("$.months[2].slaBreaches").value(2))
                .andExpect(jsonPath("$.months[3].requests").value(0))
                // Por revisor: quem respondeu mais primeiro.
                .andExpect(jsonPath("$.reviewers[0].name").value("Ana"))
                .andExpect(jsonPath("$.reviewers[0].answered").value(2))
                .andExpect(jsonPath("$.reviewers[0].avgResponseDays").value(1.5))
                .andExpect(jsonPath("$.reviewers[1].name").value("Bruno"))
                .andExpect(jsonPath("$.reviewers[1].slaBreaches").value(1))
                .andExpect(jsonPath("$.departments[0].department").value("HR"))
                .andExpect(jsonPath("$.departments[0].requests").value(3))
                .andExpect(jsonPath("$.reasons[0].reason").value("OTHER"))
                // Estouros de SLA: o aberto atrasado primeiro, depois o respondido fora do prazo.
                .andExpect(jsonPath("$.slaAlerts.length()").value(2))
                .andExpect(jsonPath("$.slaAlerts[0].agent").value("Quatro"))
                .andExpect(jsonPath("$.slaAlerts[0].open").value(true))
                .andExpect(jsonPath("$.slaAlerts[0].daysLate").value(1.0))
                .andExpect(jsonPath("$.slaAlerts[1].agent").value("Dois"))
                .andExpect(jsonPath("$.slaAlerts[1].reviewer").value("Bruno"))
                .andExpect(jsonPath("$.slaAlerts[1].daysLate").value(2.0));
    }

    @Test
    void shouldFilterByReviewerStatusDepartmentAndMonth() throws Exception {
        dashboard(ana, "reviewerId=" + brunoUser.getId())
                .andExpect(jsonPath("$.kpis.requests").value(1))
                .andExpect(jsonPath("$.kpis.vetoed").value(1));
        dashboard(ana, "status=OPEN")
                .andExpect(jsonPath("$.kpis.requests").value(1))
                .andExpect(jsonPath("$.kpis.openOverdue").value(1));
        dashboard(ana, "status=approved_with_conditions").andExpect(jsonPath("$.kpis.requests").value(1));
        dashboard(ana, "department=FINANCE").andExpect(jsonPath("$.kpis.requests").value(1));
        dashboard(ana, "month=3").andExpect(jsonPath("$.kpis.requests").value(4));
        dashboard(ana, "month=4")
                .andExpect(jsonPath("$.kpis.requests").value(0))
                .andExpect(jsonPath("$.kpis.avgResponseDays").doesNotExist())
                // O gráfico do ano continua completo com um mês escolhido.
                .andExpect(jsonPath("$.months[2].requests").value(4));
        dashboard(ana, "year=2025").andExpect(jsonPath("$.kpis.requests").value(0));

        dashboard(ana, "month=13").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_MONTH"));
        dashboard(ana, "status=QUALQUER").andExpect(status().isBadRequest());
        dashboard(ana, "department=RH").andExpect(status().isBadRequest());
    }

    @Test
    void shouldBeAvailableToReviewersAndAdminsOnly() throws Exception {
        dashboard(user, "").andExpect(status().isForbidden());
        dashboard(admin, "").andExpect(status().isOk()).andExpect(jsonPath("$.kpis.requests").value(4));
        mvc.perform(get("/api/dashboard/v1")).andExpect(status().isUnauthorized());
    }

    private ResultActions dashboard(String as, String query) throws Exception {
        return mvc.perform(get("/api/dashboard/v1?" + query).header(HttpHeaders.AUTHORIZATION, as));
    }

    private static Integer ticket(ResultActions sent) throws Exception {
        return JsonPath.read(body(sent.andExpect(status().isCreated()).andReturn()), "$.lastTicket.id");
    }
}
