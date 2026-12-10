import { api } from '../api.js';
import {
  $, DEPARTMENTS, departmentTag, downloadText, esc, fmtDate, head, moreButton, normalize, openDialog, showError,
  slaPill, statusPill, toast,
} from '../ui.js';
import { answeredTicketsTable, empty, response, reviewTicket, vetoNotice, viewAgent } from './curation.js';

const MAX_INSTRUCTIONS = 20000;
const PAGE = 20;

/** Modelo do arquivo .md de instruções, oferecido para download no formulário de solicitação. */
const TEMPLATE = `# Nome do agente

## Objetivo
O que o agente faz e para quem. Ex.: responde dúvidas dos colaboradores sobre a política de férias.

## Quem usa e onde
Público (ex.: colaboradores do RH) e canal (ex.: Teams, portal interno).

## Instruções
- Como o agente deve se comportar e qual tom usar.
- O passo a passo do que ele faz.

## Fontes de dados
- Documentos ou sistemas que ele consulta.
- Diga se há dados pessoais ou sigilosos (LGPD) e como são protegidos.

## Limites
- O que o agente não pode fazer nem responder.
- Quando ele deve encaminhar para uma pessoa.

## Supervisão humana
Quem acompanha as respostas e como reportar um problema.

## Exemplos
**Pergunta:** ...
**Resposta esperada:** ...
`;

const TIPS = [
  'Comece com um título: <code># Nome do agente</code>. O arquivo precisa ter pelo menos um.',
  'Diga quais dados o agente usa e se há dados pessoais (LGPD).',
  'Liste o que ele não pode fazer e quando deve chamar uma pessoa.',
  'Dê exemplos de perguntas e das respostas esperadas.',
  'Até 20.000 caracteres. O revisor lê o arquivo inteiro antes de dar o parecer.',
];

/**
 * Agentes. Usuário: vê os agentes liberados para todos, solicita a liberação de novos (abre um ticket com o arquivo
 * .md) e acompanha as próprias solicitações. Revisor: responde os tickets dentro do prazo (SLA) com parecer
 * favorável, favorável com condicionantes ou veto.
 */
export default {
  title: 'Agentes',

  async render(el, { user }) {
    const reviewer = user.role === 'REVIEWER';
    const tabs = reviewer
      ? [['open', 'Solicitações abertas'], ['answered', 'Respondidas'], ['released', 'Liberados para todos']]
      : [['released', 'Liberados para todos'], ['mine', 'Meus agentes']];
    let tab = tabs[0][0];
    let shown = PAGE;

    el.innerHTML = (reviewer
      ? head('CURADORIA', 'Agentes',
        'Responda as solicitações de liberação dentro do prazo. Pareceres favoráveis liberam o agente para todos.')
      : head('ESPAÇO DE TRABALHO', 'Agentes',
        'Use os agentes já liberados pela governança ou solicite a liberação de um novo.',
        '<button class="btn" type="button" data-action="new">+ Solicitar liberação de agente</button>')) + `
      <div class="panel">
        <div class="chips" role="tablist">
          ${tabs.map(([id, text], i) => `<button type="button" class="chip ${i === 0 ? 'active' : ''}" role="tab"
            aria-selected="${i === 0}" data-tab="${id}">${text}<span class="count ${id === 'open' ? '' : 'neutral'}"
            data-count="${id}"></span></button>`).join('')}
        </div>
        <div class="toolbar">
          <input type="search" id="q" placeholder="Buscar por nome, descrição, modelo ou pessoa" aria-label="Buscar agentes">
          <select id="dept" aria-label="Filtrar por departamento">
            <option value="">Todos os departamentos</option>
            ${Object.entries(DEPARTMENTS).map(([code, label]) => `<option value="${code}">${esc(label)}</option>`).join('')}
          </select>
          <select id="decision" aria-label="Filtrar por parecer" ${tab === 'released' ? '' : 'hidden'}>
            <option value="">Todos os pareceres</option>
            <option value="APPROVED">Favorável</option>
            <option value="APPROVED_WITH_CONDITIONS">Favorável com condicionantes</option>
          </select>
        </div>
        <div id="list"></div>
      </div>`;

    let agents = [];
    let tickets = [];

    const matches = (agent) => {
      const department = $('#dept', el).value;
      if (department && agent.department !== department) return false;
      const query = normalize($('#q', el).value.trim());
      if (!query) return true;
      return normalize([agent.name, agent.description, agent.owner.name, agent.model.name, agent.model.site,
        DEPARTMENTS[agent.department]].join(' ')).includes(query);
    };

    // Liberados: parecer favorável, com ou sem condicionantes (o mesmo critério do selo de cada card).
    const matchesDecision = (agent) => {
      const decision = $('#decision', el).value;
      if (!decision) return true;
      return (decision === 'APPROVED_WITH_CONDITIONS') === Boolean(agent.lastTicket?.conditions);
    };

    const load = async () => {
      if (tab === 'open' || tab === 'answered') {
        tickets = await api.get(`/tickets/v1?status=${tab}`);
        // Abertos: o prazo mais próximo primeiro. Respondidos: a resposta mais recente primeiro.
        if (tab === 'open') tickets.sort((a, b) => new Date(a.dueAt) - new Date(b.dueAt));
        else tickets.sort((a, b) => new Date(b.answeredAt) - new Date(a.answeredAt));
      } else {
        agents = await api.get('/agents/v1');
      }
      draw();
      counts();
    };

    const draw = () => {
      const list = $('#list', el);
      if (tab === 'open') list.innerHTML = openTicketsTable(tickets.filter((t) => matches(t.agent)), shown);
      if (tab === 'answered') list.innerHTML = answeredTicketsTable(tickets.filter((t) => matches(t.agent)), shown);
      if (tab === 'mine') list.innerHTML = myAgentsTable(agents.filter((a) => a.owner.id === user.id && matches(a)), shown);
      if (tab === 'released') {
        list.innerHTML = catalog(agents.filter((a) => a.status === 'APPROVED' && matchesDecision(a) && matches(a)), shown);
      }
    };

    const counts = async () => {
      const set = (id, n) => { const c = $(`[data-count="${id}"]`, el); if (c) c.textContent = n ? String(n) : ''; };
      if (reviewer) {
        const open = tab === 'open' ? tickets : await api.get('/tickets/v1?status=open');
        set('open', open.length);
      }
      if (tab === 'released' || tab === 'mine') {
        set('released', agents.filter((a) => a.status === 'APPROVED').length);
        set('mine', agents.filter((a) => a.owner.id === user.id).length);
      }
    };

    const selectTab = (id) => {
      tab = id;
      shown = PAGE;
      el.querySelectorAll('[data-tab]').forEach((c) => {
        c.classList.toggle('active', c.dataset.tab === id);
        c.setAttribute('aria-selected', String(c.dataset.tab === id));
      });
      $('#decision', el).hidden = id !== 'released';
    };

    $('#q', el).addEventListener('input', () => { shown = PAGE; draw(); });
    $('#dept', el).addEventListener('change', () => { shown = PAGE; draw(); });
    $('#decision', el).addEventListener('change', () => { shown = PAGE; draw(); });

    el.addEventListener('click', async (event) => {
      const chip = event.target.closest('[data-tab]');
      if (chip) {
        selectTab(chip.dataset.tab);
        load().catch(showError);
        return;
      }
      const button = event.target.closest('[data-action]');
      if (!button) return;
      const { action, id } = button.dataset;
      try {
        if (action === 'more') {
          shown += PAGE;
          draw();
        }
        if (action === 'new' || action === 'edit') {
          const agent = action === 'edit' ? agents.find((a) => a.id === id) : null;
          if (await requestForm(agent)) {
            toast(agent
              ? 'Solicitação reenviada: um novo ticket foi aberto para revisão.'
              : 'Solicitação enviada: ticket aberto para revisão.');
            selectTab('mine');
            await load();
          }
        }
        if (action === 'view') await viewAgent(agents.find((a) => a.id === id));
        if (action === 'download') {
          const agent = agents.find((a) => a.id === id);
          downloadText(agent.instructionsFileName, `${agent.instructions}\n`);
        }
        if (action === 'review') {
          const answered = await reviewTicket(tickets.find((t) => String(t.id) === id));
          if (answered) {
            toast(answeredMessage(answered));
            await load();
          }
        }
      } catch (error) {
        showError(error);
      }
    });

    await load();
  },
};

function answeredMessage(t) {
  if (t.decision === 'VETOED') return `Ticket #${t.id}: ${t.agent.name} foi vetado.`;
  const how = t.decision === 'APPROVED_WITH_CONDITIONS' ? ', com condicionantes' : '';
  return `Ticket #${t.id}: parecer favorável${how}. ${t.agent.name} está liberado para todos.`;
}

// --- listas ---

const modelCell = (m) => `${esc(m.name)}<br><span class="muted">${esc(m.site)}</span>`;
const agentCell = (a) => `<strong>${esc(a.name)}</strong> ${departmentTag(a.department)}
  <br><span class="muted wraptext">${esc(a.description)}</span>`;

/** Catálogo dos agentes liberados para todos: o que fazem, de qual departamento e em que condições usar. */
function catalog(agents, shown) {
  if (!agents.length) return empty('Nenhum agente liberado encontrado.');
  return `<div class="catalog">${agents.slice(0, shown).map((a) => `
    <article class="card">
      <div class="row between">${departmentTag(a.department)}
        ${a.lastTicket?.conditions ? '<span class="pill amber">Com condicionantes</span>' : '<span class="pill green">✓ Liberado</span>'}</div>
      <h3>${esc(a.name)}</h3>
      <p>${esc(a.description)}</p>
      ${a.lastTicket?.conditions ? `<p class="conditions"><b>Condicionantes:</b> ${esc(a.lastTicket.conditions)}</p>` : ''}
      <div class="meta">
        <span>Modelo: <b>${esc(a.model.name)}</b> · ${esc(a.model.site)}</span>
        <span>Solicitado por ${esc(a.owner.name)}${a.lastTicket?.answeredAt ? ` · liberado em ${esc(fmtDate(a.lastTicket.answeredAt))}` : ''}</span>
      </div>
      <div class="cardactions">
        <button class="textbtn" type="button" data-action="view" data-id="${esc(a.id)}">Ver detalhes e histórico</button>
        <button class="textbtn" type="button" data-action="download" data-id="${esc(a.id)}" title="Baixar o arquivo de instruções">⤓ .md</button>
      </div>
    </article>`).join('')}</div>${moreButton(agents.length, shown)}`;
}

function myAgentsTable(agents, shown) {
  if (!agents.length) {
    return empty('Nenhum agente seu encontrado. Use <b>+ Solicitar liberação de agente</b> para pedir a revisão de um.');
  }
  return `<div class="tablewrap"><table>
    <thead><tr><th>Agente</th><th>Modelo</th><th>Status</th><th>Resposta da revisão</th><th>Ações</th></tr></thead>
    <tbody>${agents.slice(0, shown).map((a) => `<tr>
      <td>${agentCell(a)}</td>
      <td>${modelCell(a.model)}</td>
      <td>${statusPill(a.status)}</td>
      <td class="wraptext">${response(a.lastTicket)}
        ${a.status === 'VETOED' && !a.resubmissionAllowed ? '<span class="muted">Sem nova revisão.</span>' : ''}</td>
      <td class="actions">
        <button class="textbtn" type="button" data-action="view" data-id="${esc(a.id)}">Ver detalhes</button>
        ${a.status === 'VETOED' && a.resubmissionAllowed
          ? `<button class="textbtn" type="button" data-action="edit" data-id="${esc(a.id)}">Corrigir e reenviar</button>` : ''}
      </td>
    </tr>`).join('')}</tbody></table></div>${moreButton(agents.length, shown)}`;
}

/** Tickets abertos, do prazo mais próximo (ou já estourado) para o mais distante. */
function openTicketsTable(tickets, shown) {
  if (!tickets.length) return empty('Nenhuma solicitação aberta encontrada. Tudo revisado.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Ticket</th><th>Agente</th><th>Modelo</th><th>Solicitado por</th><th>Prazo (SLA)</th><th>Ação</th></tr></thead>
    <tbody>${tickets.slice(0, shown).map((t) => `<tr>
      <td><b>#${t.id}</b><br><span class="muted">${esc(fmtDate(t.openedAt))}</span></td>
      <td>${agentCell(t.agent)}</td>
      <td>${modelCell(t.agent.model)}</td>
      <td>${esc(t.agent.owner.name)}</td>
      <td>${slaPill(t)}<br><span class="muted">${esc(fmtDate(t.dueAt))}</span></td>
      <td class="actions"><button class="btn sm" type="button" data-action="review" data-id="${t.id}">Revisar →</button></td>
    </tr>`).join('')}</tbody></table></div>${moreButton(tickets.length, shown)}`;
}

// --- solicitação de liberação ---

/** Confere o arquivo no navegador com as mesmas regras da API; devolve a mensagem de erro ou null. */
function checkFile(name, text) {
  if (!/\.md$/i.test(name)) return 'O arquivo de instruções precisa ser .md (Markdown).';
  if (!text.trim()) return 'O arquivo .md está vazio.';
  if (text.length > MAX_INSTRUCTIONS) return 'O arquivo .md pode ter até 20.000 caracteres.';
  if (!/^#{1,6}\s+\S/m.test(text)) {
    return 'O arquivo .md precisa ter pelo menos um título (ex.: # Nome do agente). Use o modelo de arquivo.';
  }
  return null;
}

const fileInfo = (file) => `<b>📄 ${esc(file.name)}</b>
  <span class="muted">${file.text.length.toLocaleString('pt-BR')} caracteres ·
  ${file.text.split('\n').length.toLocaleString('pt-BR')} linhas</span>`;

/** Solicitação de liberação (ou correção e reenvio após um veto). O arquivo .md é obrigatório. */
async function requestForm(agent) {
  const models = await api.get('/models/v1');
  if (!models.length) {
    toast('Nenhum modelo homologado ainda. Fale com a governança.', 'error');
    return null;
  }
  let file = agent ? { name: agent.instructionsFileName, text: agent.instructions } : null;

  const promise = openDialog({
    title: agent ? `Corrigir e reenviar “${esc(agent.name)}”` : 'Solicitar liberação de agente',
    wide: true,
    body: `
      ${vetoNotice(agent?.lastTicket)}
      <div class="fields">
        <div><label for="a-name">Nome do agente *</label>
          <input id="a-name" name="name" required maxlength="120" value="${esc(agent?.name)}" placeholder="Ex.: Assistente de projetos"></div>
        <div><label for="a-dept">Departamento *</label>
          <select id="a-dept" name="department" required>
            <option value="">Escolha o departamento</option>
            ${Object.entries(DEPARTMENTS).map(([code, label]) => `<option value="${code}"
              ${code === agent?.department ? 'selected' : ''}>${esc(label)}</option>`).join('')}
          </select></div>
        <div class="full"><label for="a-desc">O que o agente faz *</label>
          <input id="a-desc" name="description" required maxlength="500" value="${esc(agent?.description)}"
            placeholder="Resumo em uma frase"></div>
        <div class="full"><label for="a-model">Modelo de IA homologado *</label>
          <select id="a-model" name="modelId" required>
            <option value="">Escolha um modelo homologado</option>
            ${models.map((m) => `<option value="${esc(m.id)}" ${m.id === agent?.model.id ? 'selected' : ''}>${esc(m.name)} · ${esc(m.site)}</option>`).join('')}
          </select>
          <p class="hint">Só aparecem os modelos homologados pela empresa. Precisa de outro? Veja
            <a class="link" href="#/modelos" data-close>Modelos homologados</a>: novos modelos passam pelo fluxo
            corporativo (Arquitetura, POC e orçamento).</p></div>
        <div class="full">
          <span class="fieldlabel">Arquivo de instruções (.md) *</span>
          <div class="dropzone" id="a-drop">
            <div id="a-file-info">${file ? fileInfo(file) : '<span class="muted">Nenhum arquivo anexado. Arraste o arquivo .md para cá ou escolha abaixo.</span>'}</div>
            <div class="row">
              <button type="button" class="btn light sm" id="a-pick">${file ? 'Trocar arquivo .md' : 'Escolher arquivo .md'}</button>
              <input type="file" id="a-file" accept=".md,text/markdown" hidden>
              <button type="button" class="textbtn" id="a-template">⤓ Baixar modelo de arquivo</button>
            </div>
          </div>
          <div class="form-error" id="a-file-error" role="alert"></div>
          <pre class="instructions" id="a-preview" ${file ? '' : 'hidden'}>${esc(file?.text)}</pre>
        </div>
      </div>
      <details class="tips"><summary>Dicas para escrever o arquivo .md</summary>
        <ul>${TIPS.map((tip) => `<li>${tip}</li>`).join('')}</ul></details>
      <p class="hint">Ao enviar, um ticket é aberto com prazo de resposta (SLA) e um revisor dá o parecer.</p>`,
    actions: [{
      label: agent ? 'Reenviar para revisão' : 'Enviar solicitação',
      value: 'send',
      run: (form) => {
        if (!file) throw new Error('Anexe o arquivo .md com as instruções do agente.');
        const value = (name) => form.elements.namedItem(name).value.trim();
        const body = {
          name: value('name'), description: value('description'), department: value('department'),
          instructions: file.text, instructionsFileName: file.name, modelId: value('modelId'),
        };
        return agent ? api.put(`/agents/v1/${agent.id}`, body) : api.post('/agents/v1', body);
      },
    }],
  });

  const dialog = document.querySelector('dialog:last-of-type');
  const input = $('#a-file', dialog);
  const error = $('#a-file-error', dialog);

  const attach = async (chosen) => {
    if (!chosen) return;
    const text = (await chosen.text()).replace(/^﻿/, '').replace(/\r\n/g, '\n');
    const problem = checkFile(chosen.name, text);
    error.textContent = problem || '';
    if (problem) return;
    file = { name: chosen.name, text };
    $('#a-file-info', dialog).innerHTML = fileInfo(file);
    $('#a-preview', dialog).textContent = text;
    $('#a-preview', dialog).hidden = false;
    $('#a-pick', dialog).textContent = 'Trocar arquivo .md';
  };

  $('#a-pick', dialog).addEventListener('click', () => input.click());
  input.addEventListener('change', async () => { await attach(input.files[0]); input.value = ''; });
  $('#a-template', dialog).addEventListener('click', () => downloadText('modelo-agente.md', TEMPLATE));
  dialog.querySelectorAll('[data-close]').forEach((link) => link.addEventListener('click', () => dialog.close()));
  const drop = $('#a-drop', dialog);
  drop.addEventListener('dragover', (event) => { event.preventDefault(); drop.classList.add('over'); });
  drop.addEventListener('dragleave', () => drop.classList.remove('over'));
  drop.addEventListener('drop', (event) => {
    event.preventDefault();
    drop.classList.remove('over');
    attach(event.dataTransfer.files[0]);
  });
  return promise;
}
