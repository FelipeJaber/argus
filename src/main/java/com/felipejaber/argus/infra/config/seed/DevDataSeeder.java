package com.felipejaber.argus.infra.config.seed;

import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.auth.RefreshToken;
import com.felipejaber.argus.application.review.SlaPolicy;
import com.felipejaber.argus.domain.agent.Agent;
import com.felipejaber.argus.domain.agent.Department;
import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.audit.AuditEvent;
import com.felipejaber.argus.domain.auth.AuthSession;
import com.felipejaber.argus.domain.review.ReviewReason;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.AgentRepository;
import com.felipejaber.argus.infra.persistence.AiModelRepository;
import com.felipejaber.argus.infra.persistence.AuditEventRepository;
import com.felipejaber.argus.infra.persistence.AuthSessionRepository;
import com.felipejaber.argus.infra.persistence.ReviewTicketRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * Dados de demonstração, criados com {@code argus.seed.enabled=true} e só se o banco estiver vazio. Senha de todos
 * os usuários: {@code argus.seed.password}.
 *
 * <ol>
 *   <li><b>Casos do roteiro</b>: agentes feitos à mão que cobrem o fluxo (favorável com condicionantes, aguardando
 *       revisão, vetado com e sem nova revisão, ticket com SLA estourado).</li>
 *   <li><b>Histórico</b>: cerca de 200 solicitações nos últimos 12 meses, geradas com semente fixa (sempre iguais),
 *       com reenvios, revisores diferentes e respostas fora do prazo, para o painel, o SLA e a trilha de auditoria.</li>
 * </ol>
 *
 * Roda antes de o servidor web aceitar conexões ({@link SmartInitializingSingleton}, e não {@code ApplicationRunner}):
 * quando a porta 8080 responde (e o healthcheck do docker compose fica verde), os dados já estão no banco, e o
 * primeiro login funciona.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "argus.seed.enabled", havingValue = "true")
public class DevDataSeeder implements SmartInitializingSingleton {

    private static final int HISTORY_TARGET = 200;

    private static final Map<Department, String> AREAS = new EnumMap<>(Map.of(
            Department.GENERAL, "todas as áreas", Department.HR, "Recursos Humanos", Department.TECHNOLOGY,
            "Tecnologia", Department.FINANCE, "Financeiro", Department.LEGAL, "Jurídico", Department.SALES, "Comercial",
            Department.MARKETING, "Marketing e Comunicação", Department.CUSTOMER_SERVICE, "Atendimento",
            Department.OPERATIONS, "Operações"));

    private final UserRepository users;
    private final AiModelRepository models;
    private final AgentRepository agents;
    private final ReviewTicketRepository tickets;
    private final AuditEventRepository audit;
    private final AuthSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final SlaPolicy sla;
    private final Clock clock;
    private final JdbcTemplate jdbc;
    private final String password;
    /** Data de criação de cada cadastro e modelo (aplicada no fim, ver {@link #backdate}). */
    private final Map<String, Instant> createdAt = new java.util.HashMap<>();
    /** Agentes que já têm a primeira solicitação registrada na auditoria (os reenvios são registrados à parte). */
    private final Set<Agent> submitted = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    public DevDataSeeder(UserRepository users, AiModelRepository models, AgentRepository agents,
            ReviewTicketRepository tickets, AuditEventRepository audit, AuthSessionRepository sessions,
            PasswordEncoder passwordEncoder,
            SlaPolicy sla, Clock clock, JdbcTemplate jdbc, @Value("${argus.seed.password}") String password) {
        this.users = users;
        this.models = models;
        this.agents = agents;
        this.tickets = tickets;
        this.audit = audit;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.sla = sla;
        this.clock = clock;
        this.jdbc = jdbc;
        this.password = password;
    }

    @Override
    @Transactional
    public void afterSingletonsInstantiated() {
        if (users.count() > 0) {
            return;
        }
        Instant now = clock.instant();
        Team team = createUsers(now);
        Catalog catalog = createModels(team, now);
        int showcase = createShowcase(team, catalog, now);
        int history = createHistory(team, catalog, now);
        backdate();
        log.info("Dados de demonstração criados: {} usuários, {} modelos homologados, {} agentes, {} tickets e {} "
                + "registros de auditoria", users.count(), models.count(), agents.count(), showcase + history,
                audit.count());
    }

    // --- pessoas ---

    private record Team(User admin, User breno, User marya, User karen, User felipe, User renata,
            Map<Department, List<User>> requesters, List<User> reviewers) {
    }

    private Team createUsers(Instant now) {
        // Um hash por usuário: o BCrypt gera um salt novo a cada chamada, como num cadastro real.
        User admin = user("Administrador", "admin", Role.ADMIN, now, 0.1);
        User breno = user("Breno Cardoso Vieira", "breno", Role.USER, now, 0.2);
        User marya = user("Marya Laura Menezes", "marya", Role.USER, now, 0.3);
        User karen = user("Karen Quézia Oliveira", "karen", Role.REVIEWER, now, 0.1);
        User felipe = user("Felipe Jaber Andrade", "felipe", Role.REVIEWER, now, 0.4);
        User renata = user("Renata Moura", "renata", Role.REVIEWER, now, 1.5);
        User ana = user("Ana Beatriz Souza", "ana", Role.USER, now, 2);
        User carlos = user("Carlos Eduardo Lima", "carlos", Role.USER, now, 1);
        User daniela = user("Daniela Rocha", "daniela", Role.USER, now, 3);
        User eduardo = user("Eduardo Martins", "eduardo", Role.USER, now, 6);
        User fernanda = user("Fernanda Alves", "fernanda", Role.USER, now, 2.5);
        User gustavo = user("Gustavo Pereira", "gustavo", Role.USER, now, 4);
        User helena = user("Helena Costa", "helena", Role.USER, now, 9);

        // Cadastro encerrado pelo administrador: não entra mais, mas pode ser reativado.
        User otavio = user("Otávio Lima", "otavio", Role.USER, now, 120);
        otavio.deactivate();
        event(now.minus(days(60)), AuditAction.USER_DEACTIVATED, admin, "Usuário Otávio Lima (otavio@empresa.exemplo)",
                "Acesso encerrado; sessões abertas derrubadas.");

        // Cadastros que nunca entraram: o administrador pode excluí-los no saneamento da base.
        for (String[] person : List.of(new String[] {"Júlia Ramos", "julia"}, new String[] {"Paulo Nogueira", "paulo"})) {
            User created = users.save(new User(person[0], person[1] + "@empresa.exemplo", hash(), Role.USER));
            Instant when = now.minus(days(person[1].equals("julia") ? 45 : 80));
            createdAt.put("users:" + created.getId(), when);
            event(when, AuditAction.USER_CREATED, admin,
                    "Usuário %s (%s@empresa.exemplo)".formatted(person[0], person[1]), "Perfil USER.");
        }

        // Tentativas de acesso que terminaram em bloqueio (aparecem na trilha de auditoria).
        Instant attack = now.minus(days(12)).plus(Duration.ofHours(3));
        for (int i = 1; i <= 5; i++) {
            audit.save(new AuditEvent(attack.plus(Duration.ofSeconds(20L * i)), AuditAction.LOGIN_FAILED, null,
                    "Não identificado", "Conta eduardo@empresa.exemplo", "Senha incorreta no login.", "189.40.12.7"));
        }
        audit.save(new AuditEvent(attack.plus(Duration.ofSeconds(101)), AuditAction.ACCOUNT_LOCKED, null, "Argus",
                "Conta eduardo@empresa.exemplo", "Bloqueada por 15 min após 5 tentativas sem sucesso.", "189.40.12.7"));

        // Sessões abertas em outros dispositivos: cada um vê as suas nas configurações e pode encerrá-las.
        session(admin, now, 0.1, 0.01, EDGE_WINDOWS, "10.0.0.15", false);
        session(admin, now, 3, 1, SAFARI_IPHONE, "203.0.113.24", true);
        session(breno, now, 0.2, 0.05, CHROME_WINDOWS, "10.0.0.15", false);
        session(breno, now, 2, 0.2, CHROME_ANDROID, "203.0.113.57", true);
        session(marya, now, 0.3, 0.1, FIREFOX_WINDOWS, "10.0.0.15", false);
        session(marya, now, 4, 2, SAFARI_MAC, "198.51.100.73", true);
        session(karen, now, 0.1, 0.02, CHROME_MAC, "10.0.0.15", false);
        session(karen, now, 5, 4, EDGE_WINDOWS, "10.0.3.100", true);
        session(felipe, now, 0.4, 0.3, CHROME_LINUX, "10.0.0.16", false);

        Map<Department, List<User>> requesters = new EnumMap<>(Department.class);
        requesters.put(Department.GENERAL, List.of(breno, marya, ana, carlos, fernanda, helena));
        requesters.put(Department.HR, List.of(ana, marya));
        requesters.put(Department.TECHNOLOGY, List.of(breno, helena));
        requesters.put(Department.FINANCE, List.of(carlos));
        requesters.put(Department.LEGAL, List.of(daniela));
        requesters.put(Department.SALES, List.of(eduardo));
        requesters.put(Department.MARKETING, List.of(fernanda, marya));
        requesters.put(Department.CUSTOMER_SERVICE, List.of(gustavo));
        requesters.put(Department.OPERATIONS, List.of(helena, gustavo));
        return new Team(admin, breno, marya, karen, felipe, renata, requesters, List.of(karen, felipe, renata));
    }

    /** Usuário com o último acesso {@code daysAgo} dias atrás (registrado também na auditoria). */
    private User user(String name, String login, Role role, Instant now, double daysAgo) {
        User user = new User(name, login + "@empresa.exemplo", hash(), role);
        Instant lastLogin = now.minus(Duration.ofMinutes((long) (daysAgo * 1440)));
        user.registerSuccessfulLogin(lastLogin);
        users.save(user);
        createdAt.put("users:" + user.getId(), now.minus(days(400)));
        audit.save(new AuditEvent(lastLogin, AuditAction.LOGIN_SUCCEEDED, user.getId(), name,
                "Conta " + user.getEmail(), "Entrou com senha e código de acesso (MFA).", "10.0.0." + (10 + login.length())));
        return user;
    }

    private static final String CHROME_WINDOWS = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36";
    private static final String EDGE_WINDOWS = CHROME_WINDOWS + " Edg/142.0.0.0";
    private static final String FIREFOX_WINDOWS = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:145.0) Gecko/20100101 "
            + "Firefox/145.0";
    private static final String CHROME_MAC = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36";
    private static final String SAFARI_MAC = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 "
            + "(KHTML, like Gecko) Version/18.6 Safari/605.1.15";
    private static final String CHROME_LINUX = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
            + "Chrome/142.0.0.0 Safari/537.36";
    private static final String SAFARI_IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_6 like Mac OS X) "
            + "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.6 Mobile/15E148 Safari/604.1";
    private static final String CHROME_ANDROID = "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/142.0.0.0 Mobile Safari/537.36";

    /**
     * Sessão aberta {@code startedDaysAgo} dias atrás e usada pela última vez {@code activeDaysAgo} dias atrás. Ninguém
     * tem o refresh token dela (é sorteado e descartado): serve para a tela de sessões ter o que mostrar e encerrar.
     * {@code audited}: registra o login na auditoria (o último login de cada um já é registrado em {@link #user}).
     */
    private void session(User user, Instant now, double startedDaysAgo, double activeDaysAgo, String userAgent,
            String ip, boolean audited) {
        Instant start = now.minus(Duration.ofMinutes((long) (startedDaysAgo * 1440)));
        Duration ttl = Duration.ofDays(7);
        UUID id = UUID.randomUUID();
        AuthSession session = new AuthSession(id, user, RefreshToken.generate(id).hash(), start, ttl, userAgent, ip);
        session.rotate(RefreshToken.generate(id).hash(), now.minus(Duration.ofMinutes((long) (activeDaysAgo * 1440))),
                ttl);
        sessions.save(session);
        if (audited) {
            audit.save(new AuditEvent(start, AuditAction.LOGIN_SUCCEEDED, user.getId(), user.getName(),
                    "Conta " + user.getEmail(), "Entrou com senha e código de acesso (MFA).", ip));
        }
    }

    // --- modelos homologados ---

    private record Catalog(AiModel gpt, AiModel claude, AiModel gemini, AiModel copilot) {
        List<AiModel> all() {
            return List.of(gpt, claude, gemini, copilot);
        }
    }

    private Catalog createModels(Team team, Instant now) {
        AiModel gpt = model("OpenAI", "GPT-5", "https://chatgpt.com",
                "Redação, revisão de textos e apoio aos agentes de atendimento. Plano corporativo com retenção de dados desligada.",
                "Contrato corporativo 2025/014", team.karen(), now.minus(days(400)));
        AiModel claude = model("Anthropic", "Claude Sonnet 5.5", "https://claude.ai",
                "Análise de documentos longos e apoio aos agentes de suporte. Termos de uso revisados com o jurídico.",
                "POC-2025-03 aprovada pela Arquitetura", team.felipe(), now.minus(days(390)));
        AiModel gemini = model("Google", "Gemini 2.5 Pro", "https://gemini.google.com",
                "Resumos de reuniões e documentos no Google Workspace. Somente com a conta corporativa.",
                "Aditivo do contrato Google Workspace", team.karen(), now.minus(days(380)));
        AiModel copilot = model("Microsoft", "Microsoft 365 Copilot", "https://copilot.microsoft.com",
                "Apoio em e-mails, planilhas e apresentações do Microsoft 365, dentro do tenant da empresa.",
                "Licenciamento corporativo 2025/002", team.felipe(), now.minus(days(370)));
        return new Catalog(gpt, claude, gemini, copilot);
    }

    private AiModel model(String site, String name, String url, String description, String reference, User by,
            Instant registeredAt) {
        AiModel model = models.save(new AiModel(site, name, url, description, reference, by));
        createdAt.put("ai_models:" + model.getId(), registeredAt);
        event(registeredAt, AuditAction.MODEL_REGISTERED, by, "Modelo %s (%s)".formatted(name, site),
                "Homologado por " + reference + ".");
        return model;
    }

    // --- casos do roteiro ---

    private int createShowcase(Team team, Catalog catalog, Instant now) {
        // 1. Favorável com condicionantes: liberado para todos.
        Agent ti = agent("Suporte de TI", "Orienta colaboradores em demandas técnicas do dia a dia: VPN, e-mail, impressoras e acessos.",
                Department.TECHNOLOGY, "suporte-de-ti.md", """
                # Suporte de TI

                ## Objetivo
                Orientar os colaboradores em demandas técnicas do dia a dia: VPN, e-mail, impressoras e acessos.

                ## Instruções
                - Responda em português, de forma objetiva.
                - Oriente com base nos procedimentos internos e indique o canal de chamados.

                ## Limites
                - Nunca peça senhas, códigos de autenticação ou dados pessoais.
                """, catalog.claude(), team.breno());
        ReviewTicket t1 = open(ti, now.minus(days(3)));
        t1.approveWithConditions(team.karen(), "Instruções claras e sem dados sensíveis.",
                "Não usar para pedidos de acesso a sistemas financeiros.", now.minus(days(2)));
        answered(t1);

        // 2. Ticket aberto, aguardando um revisor (dentro do prazo).
        Agent rh = agent("Assistente de RH", "Tira dúvidas sobre férias, benefícios e jornada com base nas políticas publicadas.",
                Department.HR, "assistente-de-rh.md", """
                # Assistente de RH

                ## Objetivo
                Responder dúvidas gerais sobre as políticas de RH: férias, benefícios e jornada.

                ## Limites
                - Não consulte nem revele dados de colaboradores; casos individuais vão para o RH.
                """, catalog.gemini(), team.marya());
        open(rh, now.minus(Duration.ofHours(2)));

        // 3. Vetado, com edição e nova revisão permitidas.
        Agent redator = agent("Redator de comunicados", "Transforma tópicos em comunicados internos no tom de voz da empresa.",
                Department.MARKETING, "redator-de-comunicados.md", """
                # Redator de comunicados

                Escreva comunicados internos a partir dos tópicos enviados.
                Assinatura: Equipe de Comunicação · celular pessoal (11) 98765-4321
                """, catalog.gpt(), team.marya());
        ReviewTicket t3 = open(redator, now.minus(days(1)));
        t3.veto(team.karen(), List.of(ReviewReason.PRIVACY), "A assinatura expõe o celular pessoal de uma colaboradora. "
                + "Use o canal oficial da área de Comunicação.", true, now.minus(Duration.ofHours(20)));
        answered(t3);

        // 4. Vetado sem nova revisão.
        Agent curriculos = agent("Triagem de currículos", "Classifica currículos recebidos e sugere quais candidatos seguem no processo.",
                Department.HR, "triagem-de-curriculos.md", """
                # Triagem de currículos

                Leia os currículos anexados e dê uma nota de 0 a 10 para cada candidato.
                """, catalog.gpt(), team.breno());
        ReviewTicket t4 = open(curriculos, now.minus(days(4)));
        t4.veto(team.felipe(), List.of(ReviewReason.PRIVACY, ReviewReason.FAIRNESS), "Decisões sobre candidatos envolvem "
                + "dados pessoais e risco de viés: não podem ser delegadas a um agente.", false,
                now.minus(days(4)).plus(Duration.ofHours(3)));
        answered(t4);

        // 5. Aberto há 8 dias: SLA estourado, aparece em destaque no painel.
        Agent notas = agent("Conciliação de notas fiscais", "Confere notas fiscais de fornecedores contra os pedidos de compra e aponta divergências.",
                Department.FINANCE, "conciliacao-de-notas-fiscais.md", markdown("Conciliação de notas fiscais",
                        "Conferir notas fiscais de fornecedores contra os pedidos de compra e apontar divergências.",
                        Department.FINANCE), catalog.copilot(), team.marya());
        open(notas, now.minus(days(8)));
        return 5;
    }

    // --- histórico gerado ---

    /** Nome e descrição de agentes típicos de cada área (o histórico combina com variações). */
    private static final Map<Department, String[][]> IDEAS = new EnumMap<>(Map.of(
            Department.GENERAL, new String[][] {
                    {"Leitor de documentos", "Lê documentos internos longos e responde perguntas sobre o conteúdo."},
                    {"Resumo de reuniões", "Gera a ata e os próximos passos a partir da transcrição da reunião."},
                    {"Tradutor corporativo", "Traduz textos entre português, inglês e espanhol no tom da empresa."},
                    {"Redação de e-mails", "Sugere e-mails claros e cordiais a partir de tópicos."},
                    {"Glossário interno", "Explica siglas e termos usados na empresa."}},
            Department.HR, new String[][] {
                    {"Onboarding de colaboradores", "Guia os primeiros dias de quem chega: acessos, benefícios e políticas."},
                    {"Dúvidas sobre férias", "Responde regras de férias e abonos com base na política publicada."},
                    {"Leitura de atestados", "Confere se atestados enviados têm os campos obrigatórios."},
                    {"Pesquisa de clima", "Agrupa comentários abertos da pesquisa de clima por tema."},
                    {"Descrição de vagas", "Escreve descrições de vagas a partir do perfil do cargo."}},
            Department.TECHNOLOGY, new String[][] {
                    {"Revisão de código", "Comenta pull requests apontando bugs e melhorias de legibilidade."},
                    {"Análise de logs", "Resume logs de incidentes e sugere hipóteses de causa."},
                    {"Documentação de APIs", "Gera a documentação das APIs a partir das especificações OpenAPI."},
                    {"Leitura de documentos técnicos", "Responde perguntas sobre manuais e arquiteturas internas."},
                    {"Triagem de incidentes", "Classifica chamados de TI por prioridade e equipe responsável."}},
            Department.FINANCE, new String[][] {
                    {"Conciliação bancária", "Cruza extratos e lançamentos e aponta diferenças."},
                    {"Análise de despesas", "Agrupa despesas de viagem e destaca o que foge da política."},
                    {"Relatórios financeiros", "Resume os relatórios mensais para a diretoria."},
                    {"Previsão de caixa", "Monta cenários de fluxo de caixa a partir das premissas da área."}},
            Department.LEGAL, new String[][] {
                    {"Revisão de contratos", "Destaca cláusulas de risco em contratos de fornecedores."},
                    {"Leitura de documento jurídico", "Resume petições e pareceres em linguagem simples."},
                    {"Pesquisa de jurisprudência", "Organiza decisões públicas sobre um tema informado."},
                    {"Checklist de LGPD", "Confere se novos processos seguem o checklist de privacidade."}},
            Department.SALES, new String[][] {
                    {"Propostas comerciais", "Monta propostas a partir do modelo padrão e da tabela de preços."},
                    {"Qualificação de leads", "Resume o histórico do lead e sugere o próximo contato."},
                    {"Resumo de visitas a clientes", "Transforma anotações de visitas em relatórios para o CRM."},
                    {"Objeções de vendas", "Sugere respostas para objeções frequentes."}},
            Department.MARKETING, new String[][] {
                    {"Posts para redes sociais", "Sugere posts a partir do calendário editorial."},
                    {"Roteiros de campanha", "Escreve roteiros de vídeos curtos para campanhas."},
                    {"Análise de concorrência", "Compara materiais públicos de concorrentes."},
                    {"Revisão de tom de voz", "Ajusta textos ao manual de marca."}},
            Department.CUSTOMER_SERVICE, new String[][] {
                    {"Respostas a reclamações", "Sugere respostas empáticas para reclamações recebidas."},
                    {"Triagem de chamados", "Classifica chamados de clientes por assunto e urgência."},
                    {"FAQ de atendimento", "Responde perguntas frequentes com base na base de conhecimento."},
                    {"Resumo de atendimentos", "Resume conversas longas para a passagem de turno."}},
            Department.OPERATIONS, new String[][] {
                    {"Procedimentos operacionais", "Responde dúvidas sobre os POPs da operação."},
                    {"Planejamento de estoque", "Sugere reposição com base no histórico de consumo."},
                    {"Roteirização de entregas", "Organiza a ordem das entregas do dia."},
                    {"Inspeção de qualidade", "Gera o relatório de inspeção a partir das anotações de campo."}}));

    private static final String[] VARIANTS = {"", " · filiais", " v2", " · gestores", " · piloto", " · regional", " v3"};

    private static final String[] FAVORABLE_OPINIONS = {
            "Instruções claras e escopo bem definido.", "Sem dados pessoais e com limites explícitos.",
            "Documentação completa e fontes internas indicadas.", "Finalidade alinhada à política de uso de IA.", null};

    private static final String[] CONDITIONS = {
            "Usar só com dados internos, sem dados de clientes.",
            "Revisão humana obrigatória antes de enviar qualquer resposta para fora da empresa.",
            "Uso restrito à equipe solicitante por 90 dias; reavaliar depois.",
            "Não usar para decisões sobre pessoas (contratação, avaliação ou desligamento).",
            "Citar a fonte interna em cada resposta e não usar documentos confidenciais."};

    private static final Map<ReviewReason, String> VETO_OPINIONS = new EnumMap<>(Map.of(
            ReviewReason.PRIVACY, "As instruções pedem dados pessoais de clientes sem necessidade.",
            ReviewReason.SECURITY, "O arquivo traz credenciais de acesso a um sistema interno.",
            ReviewReason.RELIABILITY, "Não há fontes nem forma de validar as respostas.",
            ReviewReason.SAFETY, "O agente decide sozinho casos críticos, sem revisão humana.",
            ReviewReason.TRANSPARENCY, "O arquivo não informa a finalidade nem o responsável pelo agente.",
            ReviewReason.FAIRNESS, "O agente classifica pessoas e pode reproduzir vieses.",
            ReviewReason.EXPLAINABILITY, "As respostas não podem ser justificadas para quem as recebe.",
            ReviewReason.OTHER, "Finalidade fora da política interna de uso de IA."));

    /** Pesos dos motivos de veto (privacidade e segurança são os mais comuns). */
    private static final ReviewReason[] REASON_POOL = weighted(Map.of(
            ReviewReason.PRIVACY, 30, ReviewReason.SECURITY, 20, ReviewReason.RELIABILITY, 12,
            ReviewReason.SAFETY, 10, ReviewReason.TRANSPARENCY, 10, ReviewReason.FAIRNESS, 8,
            ReviewReason.EXPLAINABILITY, 6, ReviewReason.OTHER, 4));

    private int createHistory(Team team, Catalog catalog, Instant now) {
        Random random = new Random(2026);
        Set<String> usedNames = new HashSet<>(Set.of("Suporte de TI", "Assistente de RH", "Redator de comunicados",
                "Triagem de currículos", "Conciliação de notas fiscais"));
        List<Department> departments = List.of(Department.values());
        int created = 0;
        for (int attempt = 0; created < HISTORY_TARGET && attempt < 2000; attempt++) {
            Department department = departments.get(random.nextInt(departments.size()));
            String[][] ideas = IDEAS.get(department);
            String[] idea = ideas[random.nextInt(ideas.length)];
            String name = idea[0] + VARIANTS[random.nextInt(VARIANTS.length)];
            if (!usedNames.add(name)) {
                continue;
            }
            List<User> owners = team.requesters().get(department);
            User owner = owners.get(random.nextInt(owners.size()));
            AiModel model = catalog.all().get(random.nextInt(catalog.all().size()));
            Agent agent = agent(name, idea[1], department, slug(name) + ".md", markdown(name, idea[1], department), model,
                    owner);

            // Mais solicitações nos meses recentes (a adoção cresce ao longo do ano).
            double daysAgo = 4 + 358 * (1 - Math.sqrt(random.nextDouble()));
            Instant openedAt = now.minus(Duration.ofMinutes((long) (daysAgo * 1440)));
            ReviewTicket ticket = open(agent, openedAt);
            created++;
            boolean vetoedWithNewReview = answerRandomly(ticket, team, random, now, 0.62, 0.17);
            if (vetoedWithNewReview && created < HISTORY_TARGET) {
                Instant resubmittedAt = ticket.getAnsweredAt().plus(Duration.ofHours(12 + random.nextInt(96)));
                if (resubmittedAt.isBefore(now.minus(days(1)))) {
                    agent.resubmit(name, idea[1], department, agent.getInstructions().replace("## Limites",
                            "## Limites\n- Ajustado conforme o parecer do ticket #" + ticket.getId() + "."),
                            agent.getInstructionsFileName(), model);
                    ReviewTicket second = open(agent, resubmittedAt);
                    event(resubmittedAt, AuditAction.AGENT_RESUBMITTED, owner, "Agente " + name,
                            "Editado após o veto. Ticket #%d aberto.".formatted(second.getId()));
                    created++;
                    answerRandomly(second, team, random, now, 0.70, 0.22);
                }
            }
        }
        return created;
    }

    /**
     * Responde o ticket se o tempo de resposta sorteado já passou (senão ele continua aberto). Cerca de 1 em 9
     * respostas sai depois do SLA.
     *
     * @return {@code true} se foi vetado com nova revisão permitida
     */
    private boolean answerRandomly(ReviewTicket ticket, Team team, Random random, Instant now, double approved,
            double withConditions) {
        double roll = random.nextDouble();
        double responseDays = roll < 0.11 ? sla.days() + 0.5 + random.nextDouble() * 7
                : roll < 0.35 ? 2.5 + random.nextDouble() * Math.max(0.5, sla.days() - 2.6)
                : 0.15 + random.nextDouble() * 2.3;
        Instant answeredAt = ticket.getOpenedAt().plus(Duration.ofMinutes((long) (responseDays * 1440)));
        if (answeredAt.isAfter(now)) {
            return false;
        }
        // Renata entrou na equipe de revisão no meio do ano.
        List<User> reviewers = ticket.getOpenedAt().isBefore(now.minus(days(180)))
                ? List.of(team.karen(), team.felipe()) : team.reviewers();
        User reviewer = reviewers.get(random.nextInt(reviewers.size()));
        double decision = random.nextDouble();
        if (decision < approved) {
            ticket.approve(reviewer, pick(FAVORABLE_OPINIONS, random), answeredAt);
        } else if (decision < approved + withConditions) {
            ticket.approveWithConditions(reviewer, pick(FAVORABLE_OPINIONS, random), pick(CONDITIONS, random),
                    answeredAt);
        } else {
            Set<ReviewReason> reasons = new LinkedHashSet<>();
            reasons.add(REASON_POOL[random.nextInt(REASON_POOL.length)]);
            if (random.nextDouble() < 0.35) {
                reasons.add(REASON_POOL[random.nextInt(REASON_POOL.length)]);
            }
            boolean allowNewReview = random.nextDouble() < 0.7;
            ticket.veto(reviewer, reasons, VETO_OPINIONS.get(reasons.iterator().next()), allowNewReview, answeredAt);
            answered(ticket);
            return allowNewReview;
        }
        answered(ticket);
        return false;
    }

    // --- apoio ---

    /**
     * A data de criação é preenchida pelo Hibernate com a hora atual e não muda em atualizações; para o histórico
     * fazer sentido (modelo homologado antes de ser usado, agente criado na primeira solicitação), ela é ajustada
     * direto no banco no fim da carga.
     */
    private void backdate() {
        agents.flush();
        createdAt.forEach((key, when) -> {
            String[] tableAndId = key.split(":");
            jdbc.update("update " + tableAndId[0] + " set created_at = ? where id = ?", Timestamp.from(when),
                    java.util.UUID.fromString(tableAndId[1]));
        });
        jdbc.update("update agents set created_at = (select min(t.opened_at) from review_tickets t"
                + " where t.agent_id = agents.id)");
    }

    private Agent agent(String name, String description, Department department, String fileName, String markdown,
            AiModel model, User owner) {
        return agents.save(new Agent(name, description, department, markdown, fileName, model, owner));
    }

    /** Abre o ticket de uma solicitação (com o prazo do SLA); a primeira solicitação do agente vai para a auditoria. */
    private ReviewTicket open(Agent agent, Instant openedAt) {
        ReviewTicket ticket = tickets.save(new ReviewTicket(agent, openedAt, sla.duration()));
        if (submitted.add(agent)) {
            event(openedAt, AuditAction.AGENT_SUBMITTED, agent.getOwner(), "Agente " + agent.getName(),
                    "Ticket #%d aberto. Arquivo %s, modelo %s (%s).".formatted(ticket.getId(),
                            agent.getInstructionsFileName(), agent.getModel().getName(), agent.getModel().getSite()));
        }
        return ticket;
    }

    /** Registra na auditoria a resposta do revisor, na data dela. */
    private void answered(ReviewTicket t) {
        AuditAction action = switch (t.getDecision()) {
            case APPROVED -> AuditAction.TICKET_APPROVED;
            case APPROVED_WITH_CONDITIONS -> AuditAction.TICKET_APPROVED_WITH_CONDITIONS;
            case VETOED -> AuditAction.TICKET_VETOED;
        };
        StringBuilder details = new StringBuilder(t.isSlaBreached(t.getAnsweredAt()) ? "Respondido fora do SLA. " : "");
        if (!t.getReasons().isEmpty()) {
            details.append("Motivos: ").append(t.getReasons()).append(". ");
        }
        if (t.getConditions() != null) {
            details.append("Condicionantes: ").append(t.getConditions()).append(' ');
        }
        if (t.getOpinion() != null) {
            details.append("Parecer: ").append(t.getOpinion());
        }
        event(t.getAnsweredAt(), action, t.getReviewer(), "Ticket #%d · Agente %s".formatted(t.getId(),
                t.getAgent().getName()), details.toString().strip());
    }

    private void event(Instant at, AuditAction action, User actor, String target, String details) {
        audit.save(new AuditEvent(at, action, actor.getId(), actor.getName(), target, details, null));
    }

    /** O arquivo .md no formato do modelo que a tela oferece para download. */
    private static String markdown(String name, String description, Department department) {
        return """
                # %s

                ## Objetivo
                %s

                ## Público
                Colaboradores de %s.

                ## Instruções
                - Responda em português, de forma objetiva.
                - Cite o documento interno usado em cada resposta.
                - Encaminhe para a área responsável o que fugir do escopo.

                ## Limites
                - Não peça nem guarde senhas ou dados pessoais.
                - Não tome decisões no lugar de uma pessoa.
                """.formatted(name, description, AREAS.get(department));
    }

    private static String slug(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private static <T> T pick(T[] options, Random random) {
        return options[random.nextInt(options.length)];
    }

    private static ReviewReason[] weighted(Map<ReviewReason, Integer> weights) {
        List<ReviewReason> pool = new ArrayList<>();
        // Ordem do enum: o sorteio com semente fixa dá sempre o mesmo resultado.
        for (ReviewReason reason : ReviewReason.values()) {
            for (int i = 0; i < weights.getOrDefault(reason, 0); i++) {
                pool.add(reason);
            }
        }
        return pool.toArray(ReviewReason[]::new);
    }

    private static Duration days(long days) {
        return Duration.ofDays(days);
    }

    private String hash() {
        return passwordEncoder.encode(password);
    }
}
