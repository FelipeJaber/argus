package com.felipejaber.argus.infra.config.seed;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.domain.agent.Agent;
import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.review.ReviewReason;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.AgentRepository;
import com.felipejaber.argus.infra.persistence.AiModelRepository;
import com.felipejaber.argus.infra.persistence.ReviewTicketRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * Dados de demonstração, criados com {@code argus.seed.enabled=true} (perfil dev) e só se o banco estiver vazio.
 * Senha de todos os usuários: {@code argus.seed.password}. Os sites/modelos e os agentes cobrem os casos do fluxo
 * de tickets: liberado, aguardando revisão e vetado (com e sem nova revisão). Há também um administrador e um
 * cadastro encerrado.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "argus.seed.enabled", havingValue = "true")
public class DevDataSeeder implements ApplicationRunner {

    private final UserRepository users;
    private final AiModelRepository models;
    private final AgentRepository agents;
    private final ReviewTicketRepository tickets;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String password;

    public DevDataSeeder(UserRepository users, AiModelRepository models, AgentRepository agents,
            ReviewTicketRepository tickets, PasswordEncoder passwordEncoder, Clock clock,
            @Value("${argus.seed.password}") String password) {
        this.users = users;
        this.models = models;
        this.agents = agents;
        this.tickets = tickets;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        // Um hash por usuário: o BCrypt gera um salt novo a cada chamada, como num cadastro real.
        User breno = users.save(new User("Breno Cardoso Vieira", "breno@empresa.exemplo", hash(), Role.USER));
        User marya = users.save(new User("Marya Laura Menezes", "marya@empresa.exemplo", hash(), Role.USER));
        User karen = users.save(new User("Karen Quézia Oliveira", "karen@empresa.exemplo", hash(), Role.REVIEWER));
        User felipe = users.save(new User("Felipe Jaber Andrade", "felipe@empresa.exemplo", hash(), Role.REVIEWER));
        users.save(new User("Administrador", "admin@empresa.exemplo", hash(), Role.ADMIN));
        // Cadastro encerrado pelo administrador: não entra mais, mas pode ser reativado.
        User otavio = new User("Otávio Lima", "otavio@empresa.exemplo", hash(), Role.USER);
        otavio.deactivate();
        users.save(otavio);

        Instant now = clock.instant();

        // Sites e modelos: três liberados, uma proposta aguardando revisão e uma vetada com nova revisão permitida.
        AiModel gpt = models.save(new AiModel("OpenAI", "GPT-5", "https://chatgpt.com",
                "Redação e revisão de textos internos e apoio aos agentes de atendimento.", breno));
        ReviewTicket m1 = ReviewTicket.forModel(gpt, now.minus(Duration.ofDays(10)));
        m1.validate(karen, "Plano corporativo com retenção de dados desligada.", "Não envie dados de clientes.",
                now.minus(Duration.ofDays(9)));
        tickets.save(m1);

        AiModel claude = models.save(new AiModel("Anthropic", "Claude Sonnet 5.5", "https://claude.ai",
                "Análise de documentos longos e apoio aos agentes de suporte.", marya));
        ReviewTicket m2 = ReviewTicket.forModel(claude, now.minus(Duration.ofDays(10)));
        m2.validate(felipe, "Termos de uso corporativos revisados com o jurídico.", null, now.minus(Duration.ofDays(8)));
        tickets.save(m2);

        AiModel gemini = models.save(new AiModel("Google", "Gemini 2.5 Pro", "https://gemini.google.com",
                "Resumos de reuniões e documentos no Google Workspace da empresa.", breno));
        ReviewTicket m3 = ReviewTicket.forModel(gemini, now.minus(Duration.ofDays(9)));
        m3.validate(karen, "Disponível na conta corporativa do Google Workspace.",
                "Use somente com a conta corporativa.", now.minus(Duration.ofDays(8)));
        tickets.save(m3);

        AiModel mistral = models.save(new AiModel("Mistral AI", "Mistral Large", "https://chat.mistral.ai",
                "Comparar a qualidade dos resumos de relatórios com a dos modelos já liberados.", marya));
        tickets.save(ReviewTicket.forModel(mistral, now.minus(Duration.ofHours(5))));

        // Site fictício: o veto é sobre os termos de uso de um serviço inventado para a demonstração.
        AiModel chatLivre = models.save(new AiModel("ChatLivre", "ChatLivre 4", "https://chatlivre.exemplo",
                "Gerar rascunhos de posts para as redes sociais da empresa.", breno));
        ReviewTicket m5 = ReviewTicket.forModel(chatLivre, now.minus(Duration.ofDays(2)));
        m5.veto(felipe, List.of(ReviewReason.PRIVACY, ReviewReason.SECURITY), "Os termos de uso permitem usar o conteúdo enviado para treinar os modelos do site.",
                "Reenvie se houver um plano empresarial que desligue esse uso.", true, now.minus(Duration.ofDays(1)));
        tickets.save(m5);

        // 1. Validado com ressalvas: liberado para todos.
        Agent ti = agents.save(new Agent("Suporte de TI",
                "Orienta colaboradores em demandas técnicas do dia a dia: VPN, e-mail, impressoras e acessos.",
                """
                # Suporte de TI

                Você é o assistente de suporte de TI da empresa. Responda em português, de forma objetiva.

                - Oriente com base nos procedimentos internos e indique o canal de chamados.
                - Nunca peça senhas, códigos de autenticação ou dados pessoais.
                """, claude, breno));
        ReviewTicket t1 = ReviewTicket.forAgent(ti, now.minus(Duration.ofDays(3)));
        t1.validate(karen, "Instruções claras e sem dados sensíveis.",
                "Não usar para pedidos de acesso a sistemas financeiros.", now.minus(Duration.ofDays(2)));
        tickets.save(t1);

        // 2. Ticket aberto, aguardando um revisor.
        Agent rh = agents.save(new Agent("Assistente de RH",
                "Tira dúvidas sobre férias, benefícios e jornada com base nas políticas publicadas.",
                """
                # Assistente de RH

                Responda dúvidas gerais sobre as políticas de RH: férias, benefícios e jornada.
                Não consulte nem revele dados de colaboradores; casos individuais vão para o RH.
                """, gemini, marya));
        tickets.save(ReviewTicket.forAgent(rh, now.minus(Duration.ofHours(2))));

        // 3. Vetado, com edição e nova revisão permitidas.
        Agent redator = agents.save(new Agent("Redator de comunicados",
                "Transforma tópicos em comunicados internos no tom de voz da empresa.",
                """
                # Redator de comunicados

                Escreva comunicados internos a partir dos tópicos enviados.
                Assinatura: Equipe de Comunicação · celular pessoal (11) 98765-4321
                """, gpt, marya));
        ReviewTicket t3 = ReviewTicket.forAgent(redator, now.minus(Duration.ofDays(1)));
        t3.veto(karen, List.of(ReviewReason.PRIVACY), "A assinatura expõe o celular pessoal de uma colaboradora.",
                "Use o canal oficial da área de Comunicação.", true, now.minus(Duration.ofHours(20)));
        tickets.save(t3);

        // 4. Vetado sem nova revisão.
        Agent curriculos = agents.save(new Agent("Triagem de currículos",
                "Classifica currículos recebidos e sugere quais candidatos seguem no processo.",
                """
                # Triagem de currículos

                Leia os currículos anexados e dê uma nota de 0 a 10 para cada candidato.
                """, gpt, breno));
        ReviewTicket t4 = ReviewTicket.forAgent(curriculos, now.minus(Duration.ofDays(4)));
        t4.veto(felipe, List.of(ReviewReason.PRIVACY, ReviewReason.FAIRNESS), "Decisões sobre candidatos envolvem dados pessoais e risco de viés: não podem ser delegadas a um agente.",
                null, false, now.minus(Duration.ofDays(4)).plus(Duration.ofHours(3)));
        tickets.save(t4);

        log.info("Dados de demonstração criados: 6 usuários (1 encerrado), 5 sites/modelos, 4 agentes e 9 tickets");
    }

    private String hash() {
        return passwordEncoder.encode(password);
    }
}
