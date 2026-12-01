import { api } from '../api.js';
import { $, esc, fmtDate, head, openDialog, showError, statusPill, toast } from '../ui.js';
import { answeredTicketsTable, empty, response, reviewTicket, vetoNotice } from './curation.js';

/**
 * Sites e modelos de IA. Usuário: propõe um modelo (abre um ticket), acompanha a resposta e, se permitido, edita e
 * reenvia. Revisor: responde os tickets; os validados podem ser usados nos agentes de todos.
 */
export default {
  title: 'Sites e modelos',

  async render(el, { user }) {
    const reviewer = user.role === 'REVIEWER';
    const tabs = reviewer
      ? [['open', 'Tickets abertos'], ['answered', 'Respondidos'], ['released', 'Liberados para todos']]
      : [['mine', 'Minhas propostas'], ['released', 'Liberados para todos']];
    let tab = tabs[0][0];

    el.innerHTML = (reviewer
      ? head('CURADORIA', 'Sites e modelos',
        'Responda as propostas de sites e modelos de IA. Os validados podem ser usados nos agentes de todos.')
      : head('CATÁLOGO', 'Sites e modelos',
        'Proponha os sites e modelos de IA que sua área quer usar. Depois de validados por um revisor, ficam liberados para os agentes de todos.',
        '<button class="btn" type="button" data-action="new">+ Propor modelo</button>')) + `
      <div class="panel">
        <div class="chips" role="tablist">
          ${tabs.map(([id, text], i) => `<button type="button" class="chip ${i === 0 ? 'active' : ''}" role="tab"
            aria-selected="${i === 0}" data-tab="${id}">${text}<span class="count" data-count="${id}"></span></button>`).join('')}
        </div>
        <div id="list"></div>
      </div>`;

    let models = [];
    let tickets = [];

    const load = async () => {
      if (tab === 'open' || tab === 'answered') {
        tickets = await api.get(`/tickets/v1?status=${tab}&type=model`);
      } else {
        models = await api.get('/models/v1');
      }
      draw();
    };

    const draw = () => {
      const list = $('#list', el);
      if (tab === 'open') list.innerHTML = openTicketsTable(tickets);
      if (tab === 'answered') {
        list.innerHTML = answeredTicketsTable(tickets, 'Site / modelo',
          (t) => `${modelCell(t.model)}<br><span class="muted">${esc(t.model.owner.name)}</span>`);
      }
      if (tab === 'mine') list.innerHTML = myModelsTable(models.filter((m) => m.owner.id === user.id));
      if (tab === 'released') list.innerHTML = releasedTable(models.filter((m) => m.status === 'VALIDATED'), reviewer);
    };

    const refreshOpenCount = async () => {
      if (!reviewer) return;
      const open = tab === 'open' ? tickets : await api.get('/tickets/v1?status=open&type=model');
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
        const model = action === 'edit' ? models.find((m) => m.id === id) : null;
        if (await modelForm(model)) {
          toast(model ? 'Proposta reenviada: um novo ticket foi aberto para revisão.' : 'Proposta enviada: ticket aberto para revisão.');
          tab = 'mine';
          el.querySelectorAll('[data-tab]').forEach((c) => c.classList.toggle('active', c.dataset.tab === 'mine'));
          await load();
        }
      }
      if (action === 'review') {
        const ticket = tickets.find((t) => String(t.id) === id);
        const answered = await reviewTicket(ticket,
          `Ticket #${ticket.id} · ${esc(ticket.model.name)} (${esc(ticket.model.site)})`, modelDetails(ticket.model));
        if (answered) {
          toast(answered.decision === 'VALIDATED'
            ? `Ticket #${answered.id} validado: ${answered.model.name} está liberado para os agentes.`
            : `Ticket #${answered.id} vetado.`);
          await load();
          await refreshOpenCount();
        }
      }
      if (action === 'remove') {
        const model = models.find((m) => m.id === id);
        const removed = await openDialog({
          title: 'Remover modelo?',
          body: `<p>${esc(model.name)} · ${esc(model.site)} sai do catálogo junto com o histórico de tickets dele.
            Modelos usados por algum agente não podem ser removidos.</p>`,
          actions: [{ label: 'Remover', value: 'remove', kind: 'danger', run: () => api.delete(`/models/v1/${model.id}`) }],
        });
        if (removed) {
          toast('Modelo removido.');
          await load().catch(showError);
        }
      }
    });

    await load();
    await refreshOpenCount();
  },
};

// --- tabelas ---

const modelCell = (m) => `<strong>${esc(m.name)}</strong> <span class="muted">· ${esc(m.site)}</span>
  <br><span class="muted wraptext">${esc(m.description)}</span>`;
const link = (url) => (url
  ? `<a class="link" href="${esc(url)}" target="_blank" rel="noopener noreferrer">${esc(url)} ↗</a>`
  : '<span class="muted">—</span>');

function myModelsTable(models) {
  if (!models.length) return empty('Você ainda não propôs nenhum modelo. Use <b>+ Propor modelo</b>.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Site / modelo</th><th>Endereço</th><th>Status</th><th>Resposta da revisão</th><th>Ações</th></tr></thead>
    <tbody>${models.map((m) => `<tr>
      <td>${modelCell(m)}</td>
      <td>${link(m.url)}</td>
      <td>${statusPill(m.status)}</td>
      <td class="wraptext">${response(m.lastTicket)}
        ${m.status === 'VETOED' && !m.resubmissionAllowed ? '<br><span class="muted">Sem nova revisão.</span>' : ''}</td>
      <td class="actions">${m.status === 'VETOED' && m.resubmissionAllowed
        ? `<button class="textbtn" type="button" data-action="edit" data-id="${esc(m.id)}">Editar e reenviar</button>` : ''}</td>
    </tr>`).join('')}</tbody></table></div>`;
}

function releasedTable(models, reviewer) {
  if (!models.length) return empty('Nenhum modelo liberado ainda.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Site</th><th>Modelo</th><th>Endereço</th><th>Proposto por</th><th>Ressalvas</th>${reviewer ? '<th>Ação</th>' : ''}</tr></thead>
    <tbody>${models.map((m) => `<tr>
      <td><strong>${esc(m.site)}</strong></td>
      <td>${esc(m.name)}<br><span class="muted wraptext">${esc(m.description)}</span></td>
      <td>${link(m.url)}</td>
      <td>${esc(m.owner.name)}</td>
      <td class="wraptext">${m.lastTicket?.reservations ? `<span class="reservation">${esc(m.lastTicket.reservations)}</span>` : '<span class="muted">Nenhuma</span>'}</td>
      ${reviewer ? `<td class="actions"><button class="textbtn danger" type="button" data-action="remove" data-id="${esc(m.id)}">Remover</button></td>` : ''}
    </tr>`).join('')}</tbody></table></div>`;
}

function openTicketsTable(tickets) {
  if (!tickets.length) return empty('Nenhum ticket aberto. Tudo revisado.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Ticket</th><th>Site / modelo</th><th>Endereço</th><th>Proposto por</th><th>Aberto em</th><th>Ação</th></tr></thead>
    <tbody>${tickets.map((t) => `<tr>
      <td><b>#${t.id}</b></td>
      <td>${modelCell(t.model)}</td>
      <td>${link(t.model.url)}</td>
      <td>${esc(t.model.owner.name)}</td>
      <td>${esc(fmtDate(t.openedAt))}</td>
      <td class="actions"><button class="btn sm" type="button" data-action="review" data-id="${t.id}">Revisar →</button></td>
    </tr>`).join('')}</tbody></table></div>`;
}

// --- diálogos ---

function modelDetails(m) {
  return `<div class="detail">
      <div><small>Site / provedor</small>${esc(m.site)}</div>
      <div><small>Modelo</small>${esc(m.name)}</div>
      <div><small>Endereço</small>${link(m.url)}</div>
      <div><small>Proposto por</small>${esc(m.owner.name)}</div>
      <div class="full"><small>Para que a área vai usar</small>${esc(m.description)}</div>
    </div>`;
}

function modelForm(model) {
  return openDialog({
    title: model ? `Editar e reenviar “${esc(model.name)}”` : 'Propor site ou modelo de IA',
    wide: true,
    body: `
      ${vetoNotice(model?.lastTicket)}
      <div class="fields">
        <div><label for="m-site">Site / provedor *</label>
          <input id="m-site" name="site" required maxlength="80" value="${esc(model?.site)}" placeholder="Ex.: OpenAI"></div>
        <div><label for="m-name">Modelo *</label>
          <input id="m-name" name="name" required maxlength="120" value="${esc(model?.name)}" placeholder="Ex.: GPT-5"></div>
        <div class="full"><label for="m-url">Endereço do site</label>
          <input id="m-url" name="url" type="url" maxlength="255" value="${esc(model?.url)}" placeholder="https://chatgpt.com"></div>
        <div class="full"><label for="m-desc">Para que a área vai usar *</label>
          <textarea id="m-desc" name="description" required maxlength="500" rows="3"
            placeholder="Tarefas, tipo de informação que será enviada e quem vai usar.">${esc(model?.description)}</textarea></div>
      </div>
      <p class="hint">Ao enviar, um ticket é aberto e um revisor vai validar ou vetar o modelo.</p>`,
    actions: [{
      label: model ? 'Reenviar para revisão' : 'Enviar para revisão',
      value: 'send',
      run: (form) => {
        const value = (name) => form.elements.namedItem(name).value.trim();
        const body = { site: value('site'), name: value('name'), url: value('url') || null, description: value('description') };
        return model ? api.put(`/models/v1/${model.id}`, body) : api.post('/models/v1', body);
      },
    }],
  });
}
