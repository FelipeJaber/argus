import { api } from '../api.js';
import { $, decisionPill, esc, fmtDate, head, openDialog, showError, statusPill, toast } from '../ui.js';

const MAX_INSTRUCTIONS = 20000;

/**
 * Agentes. Usuário: envia o agente (abre um ticket), acompanha as respostas e, se permitido, edita e reenvia.
 * Revisor: responde os tickets como validado (liberado para todos) ou vetado.
 */
export default {
  title: 'Agentes',

  async render(el, { user }) {
    const reviewer = user.role === 'REVIEWER';
    const tabs = reviewer
      ? [['open', 'Tickets abertos'], ['answered', 'Respondidos'], ['released', 'Liberados para todos']]
      : [['mine', 'Meus agentes'], ['released', 'Liberados para todos']];
    let tab = tabs[0][0];

    el.innerHTML = (reviewer
      ? head('REVISÃO', 'Agentes', 'Responda os tickets de revisão. Agentes validados ficam liberados para todos os usuários.')
      : head('ESPAÇO DE TRABALHO', 'Agentes',
        'Envie seus agentes para revisão. Depois de validados por um revisor, ficam liberados para todos.',
        '<button class="btn" type="button" data-action="new">+ Enviar agente</button>')) + `
      <div class="panel">
        <div class="chips" role="tablist">
          ${tabs.map(([id, text], i) => `<button type="button" class="chip ${i === 0 ? 'active' : ''}" role="tab"
            aria-selected="${i === 0}" data-tab="${id}">${text}<span class="count" data-count="${id}"></span></button>`).join('')}
        </div>
        <div id="list"></div>
      </div>`;

    let agents = [];
    let tickets = [];

    const load = async () => {
      if (tab === 'open' || tab === 'answered') {
        tickets = await api.get(`/tickets/v1?status=${tab}`);
      } else {
        agents = await api.get('/agents/v1');
      }
      draw();
    };

    const draw = () => {
      const list = $('#list', el);
      if (tab === 'open') list.innerHTML = openTicketsTable(tickets);
      if (tab === 'answered') list.innerHTML = answeredTicketsTable(tickets);
      if (tab === 'mine') list.innerHTML = myAgentsTable(agents.filter((a) => a.owner.id === user.id));
      if (tab === 'released') list.innerHTML = releasedTable(agents.filter((a) => a.status === 'VALIDATED'));
    };

    const refreshOpenCount = async () => {
      if (!reviewer) return;
      const open = tab === 'open' ? tickets : await api.get('/tickets/v1?status=open');
      $('[data-count="open"]', el).textContent = open.length ? String(open.length) : '';
    };

    el.addEventListener('click', async (event) => {
      const chip = event.target.closest('[data-tab]');
      if (chip) {
        tab = chip.dataset.tab;
        el.querySelectorAll('[data-tab]').forEach((c) => {
          c.classList.toggle('active', c === chip);
          c.setAttribute('aria-selected', String(c === chip));
        });
        load().catch(showError);
        return;
      }
      const button = event.target.closest('[data-action]');
      if (!button) return;
      const { action, id } = button.dataset;

      if (action === 'new' || action === 'edit') {
        const agent = action === 'edit' ? agents.find((a) => a.id === id) : null;
        if (await agentForm(agent)) {
          toast(agent ? 'Agente reenviado: um novo ticket foi aberto para revisão.' : 'Agente enviado: ticket aberto para revisão.');
          tab = 'mine';
          el.querySelectorAll('[data-tab]').forEach((c) => c.classList.toggle('active', c.dataset.tab === 'mine'));
          await load();
        }
      }
      if (action === 'view') {
        await viewAgent(agents.find((a) => a.id === id));
      }
      if (action === 'review') {
        const ticket = tickets.find((t) => String(t.id) === id);
        const answered = await reviewTicket(ticket);
        if (answered) {
          toast(answered.decision === 'VALIDATED'
            ? `Ticket #${answered.id} validado: ${answered.agent.name} está liberado para todos.`
            : `Ticket #${answered.id} vetado.`);
          await load();
          await refreshOpenCount();
        }
      }
    });

    await load();
    await refreshOpenCount();
  },
};

// --- tabelas ---

const modelCell = (m) => `${esc(m.name)}<br><span class="muted">${esc(m.site)}</span>`;
const agentCell = (a) => `<strong>${esc(a.name)}</strong><br><span class="muted wraptext">${esc(a.description)}</span>`;
const empty = (text) => `<div class="empty">${text}</div>`;

function response(t) {
  if (!t) return '<span class="muted">—</span>';
  if (!t.decision) return `<span class="muted">Ticket #${t.id} aguardando revisão</span>`;
  return `<b>Ticket #${t.id}</b> ${decisionPill(t.decision)}
    ${t.explanation ? `<br>${esc(t.explanation)}` : ''}
    ${t.reservations ? `<br><span class="reservation">Ressalvas: ${esc(t.reservations)}</span>` : ''}
    <br><span class="muted">${esc(t.reviewer?.name)} · ${esc(fmtDate(t.answeredAt))}</span>`;
}

function myAgentsTable(agents) {
  if (!agents.length) return empty('Você ainda não enviou nenhum agente. Use <b>+ Enviar agente</b>.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Agente</th><th>Modelo</th><th>Status</th><th>Resposta da revisão</th><th>Ações</th></tr></thead>
    <tbody>${agents.map((a) => `<tr>
      <td>${agentCell(a)}</td>
      <td>${modelCell(a.model)}</td>
      <td>${statusPill(a.status)}</td>
      <td class="wraptext">${response(a.lastTicket)}
        ${a.status === 'VETOED' && !a.resubmissionAllowed ? '<br><span class="muted">Sem nova revisão.</span>' : ''}</td>
      <td class="actions">
        <button class="textbtn" type="button" data-action="view" data-id="${esc(a.id)}">Ver</button>
        ${a.status === 'VETOED' && a.resubmissionAllowed
          ? `<button class="textbtn" type="button" data-action="edit" data-id="${esc(a.id)}">Editar e reenviar</button>` : ''}
      </td>
    </tr>`).join('')}</tbody></table></div>`;
}

function releasedTable(agents) {
  if (!agents.length) return empty('Nenhum agente liberado ainda.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Agente</th><th>Modelo</th><th>Enviado por</th><th>Ressalvas</th><th>Ações</th></tr></thead>
    <tbody>${agents.map((a) => `<tr>
      <td>${agentCell(a)}</td>
      <td>${modelCell(a.model)}</td>
      <td>${esc(a.owner.name)}</td>
      <td class="wraptext">${a.lastTicket?.reservations ? `<span class="reservation">${esc(a.lastTicket.reservations)}</span>` : '<span class="muted">Nenhuma</span>'}</td>
      <td class="actions"><button class="textbtn" type="button" data-action="view" data-id="${esc(a.id)}">Ver instruções</button></td>
    </tr>`).join('')}</tbody></table></div>`;
}

function openTicketsTable(tickets) {
  if (!tickets.length) return empty('Nenhum ticket aberto. Tudo revisado.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Ticket</th><th>Agente</th><th>Modelo</th><th>Enviado por</th><th>Aberto em</th><th>Ação</th></tr></thead>
    <tbody>${tickets.map((t) => `<tr>
      <td><b>#${t.id}</b></td>
      <td>${agentCell(t.agent)}</td>
      <td>${modelCell(t.agent.model)}</td>
      <td>${esc(t.agent.owner.name)}</td>
      <td>${esc(fmtDate(t.openedAt))}</td>
      <td class="actions"><button class="btn sm" type="button" data-action="review" data-id="${t.id}">Revisar →</button></td>
    </tr>`).join('')}</tbody></table></div>`;
}

function answeredTicketsTable(tickets) {
  if (!tickets.length) return empty('Nenhum ticket respondido ainda.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Ticket</th><th>Agente</th><th>Decisão</th><th>Explicação e ressalvas</th><th>Revisor</th></tr></thead>
    <tbody>${tickets.map((t) => `<tr>
      <td><b>#${t.id}</b></td>
      <td>${agentCell(t.agent)}<br><span class="muted">${esc(t.agent.owner.name)}</span></td>
      <td>${decisionPill(t.decision)}${t.decision === 'VETOED'
        ? `<br><span class="muted">${t.allowResubmission ? 'Nova revisão permitida' : 'Sem nova revisão'}</span>` : ''}</td>
      <td class="wraptext">${t.explanation ? esc(t.explanation) : '<span class="muted">—</span>'}
        ${t.reservations ? `<br><span class="reservation">Ressalvas: ${esc(t.reservations)}</span>` : ''}</td>
      <td>${esc(t.reviewer?.name)}<br><span class="muted">${esc(fmtDate(t.answeredAt))}</span></td>
    </tr>`).join('')}</tbody></table></div>`;
}

// --- diálogos ---

function agentDetails(a) {
  return `<div class="detail">
      <div><small>Modelo</small>${esc(a.model.name)} · ${esc(a.model.site)}</div>
      <div><small>Enviado por</small>${esc(a.owner.name)}</div>
      <div class="full"><small>Descrição</small>${esc(a.description)}</div>
    </div>
    <small class="label">Instruções</small>
    <pre class="instructions">${esc(a.instructions)}</pre>`;
}

function viewAgent(agent) {
  return openDialog({
    title: esc(agent.name),
    wide: true,
    cancelLabel: 'Fechar',
    body: `${statusPill(agent.status)}${agentDetails(agent)}
      ${agent.lastTicket?.decision ? `<div class="notice">${response(agent.lastTicket)}</div>` : ''}`,
  });
}

async function agentForm(agent) {
  const models = await api.get('/models/v1');
  if (!models.length) {
    toast('Nenhum modelo de IA cadastrado ainda. Peça a um revisor para cadastrar em Sites e modelos.', 'error');
    return null;
  }
  const t = agent?.lastTicket;
  const promise = openDialog({
    title: agent ? `Editar e reenviar “${esc(agent.name)}”` : 'Enviar agente para revisão',
    wide: true,
    body: `
      ${t?.decision === 'VETOED' ? `<div class="notice bad">Vetado no ticket #${t.id}: ${esc(t.explanation)}
        ${t.reservations ? `<br>Ressalvas: ${esc(t.reservations)}` : ''}</div>` : ''}
      <div class="fields">
        <div><label for="a-name">Nome do agente *</label>
          <input id="a-name" name="name" required maxlength="120" value="${esc(agent?.name)}" placeholder="Ex.: Assistente de projetos"></div>
        <div><label for="a-model">Modelo de IA *</label>
          <select id="a-model" name="modelId" required>
            ${models.map((m) => `<option value="${esc(m.id)}" ${m.id === agent?.model.id ? 'selected' : ''}>${esc(m.name)} · ${esc(m.site)}</option>`).join('')}
          </select></div>
        <div class="full"><label for="a-desc">O que o agente faz *</label>
          <input id="a-desc" name="description" required maxlength="500" value="${esc(agent?.description)}"
            placeholder="Resumo em uma frase"></div>
        <div class="full">
          <div class="row between"><label for="a-instr">Instruções (prompt) *</label>
            <label class="textbtn filebtn">Carregar de um arquivo .md<input type="file" accept=".md,.txt,text/markdown,text/plain" id="a-file" hidden></label></div>
          <textarea id="a-instr" name="instructions" required maxlength="${MAX_INSTRUCTIONS}" rows="10"
            placeholder="Como o agente deve se comportar, o que pode e o que não pode fazer.">${esc(agent?.instructions)}</textarea>
        </div>
      </div>
      <p class="hint">Ao enviar, um ticket é aberto e um revisor vai validar ou vetar o agente.</p>`,
    actions: [{
      label: agent ? 'Reenviar para revisão' : 'Enviar para revisão',
      value: 'send',
      run: (form) => {
        const value = (name) => form.elements.namedItem(name).value.trim();
        const body = {
          name: value('name'), description: value('description'),
          instructions: value('instructions'), modelId: value('modelId'),
        };
        return agent ? api.put(`/agents/v1/${agent.id}`, body) : api.post('/agents/v1', body);
      },
    }],
  });
  wireFileInput(document.querySelector('dialog:last-of-type'));
  return promise;
}

/** O arquivo .md é lido no navegador e só preenche o campo de instruções. */
function wireFileInput(dialog) {
  const file = $('#a-file', dialog);
  file.addEventListener('change', async () => {
    const chosen = file.files[0];
    if (!chosen) return;
    const text = await chosen.text();
    if (text.length > MAX_INSTRUCTIONS) {
      toast('O arquivo passa de 20.000 caracteres.', 'error');
    } else {
      $('#a-instr', dialog).value = text.replace(/^﻿/, '');
    }
    file.value = '';
  });
}

function reviewTicket(ticket) {
  const promise = openDialog({
    title: `Ticket #${ticket.id} · ${esc(ticket.agent.name)}`,
    wide: true,
    body: `${agentDetails(ticket.agent)}
      <fieldset class="decision">
        <legend>Decisão *</legend>
        <label class="option"><input type="radio" name="decision" value="VALIDATED" required>
          <span><b>Validar</b><br><span class="hint">O agente fica liberado para todos os usuários.</span></span></label>
        <label class="option"><input type="radio" name="decision" value="VETOED">
          <span><b>Vetar</b><br><span class="hint">O agente não é liberado. Explique o motivo.</span></span></label>
      </fieldset>
      <label for="t-expl">Explicação <small>(obrigatória ao vetar)</small></label>
      <textarea id="t-expl" name="explanation" maxlength="1000" rows="3"></textarea>
      <label for="t-res">Ressalvas <small>(opcional)</small></label>
      <textarea id="t-res" name="reservations" maxlength="1000" rows="2"
        placeholder="Condições de uso ou pontos de atenção"></textarea>
      <label class="check" id="t-allow-row" hidden><input type="checkbox" name="allowResubmission">
        Permitir que o usuário edite o agente e envie para nova revisão</label>`,
    actions: [{
      label: 'Enviar resposta',
      value: 'answer',
      run: (form) => {
        const decision = form.elements.namedItem('decision').value;
        if (!decision) throw new Error('Escolha validar ou vetar.');
        return api.post(`/tickets/v1/${ticket.id}/answer`, {
          decision,
          explanation: form.elements.namedItem('explanation').value.trim() || null,
          reservations: form.elements.namedItem('reservations').value.trim() || null,
          allowResubmission: form.elements.namedItem('allowResubmission').checked,
        });
      },
    }],
  });
  const dialog = document.querySelector('dialog:last-of-type');
  dialog.querySelectorAll('input[name="decision"]').forEach((radio) => radio.addEventListener('change', () => {
    const veto = radio.value === 'VETOED';
    $('#t-allow-row', dialog).hidden = !veto;
    $('#t-expl', dialog).required = veto;
  }));
  return promise;
}
