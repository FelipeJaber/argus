// Partes comuns da curadoria de agentes: o parecer do revisor, os detalhes do agente com o arquivo .md, a trilha
// (histórico de solicitações e respostas), a lista de tickets respondidos e o diálogo de revisão.

import { api } from '../api.js';
import {
  $, DEPARTMENTS, REASONS, decisionPill, departmentTag, downloadText, esc, fmtDate, moreButton, openDialog,
  reasonTags, slaPill,
} from '../ui.js';

export const empty = (text) => `<div class="empty">${text}</div>`;

/** Parecer do revisor: motivos do veto (NIST), justificativa e condicionantes de uso. */
export const opinion = (t) => `${reasonTags(t.reasons)}
  ${t.opinion ? `<div><span class="muted">Parecer:</span> ${esc(t.opinion)}</div>` : ''}
  ${t.conditions ? `<div class="conditions"><b>Condicionantes:</b> ${esc(t.conditions)}</div>` : ''}`;

/** Última resposta da revisão, como aparece para quem solicitou. */
export function response(t) {
  if (!t) return '<span class="muted">—</span>';
  if (!t.decision) {
    return `<span class="muted">Ticket #${t.id} aguardando revisão</span><br>${slaPill(t)}
      <span class="muted">prazo ${esc(fmtDate(t.dueAt))}</span>`;
  }
  return `<b>Ticket #${t.id}</b> ${decisionPill(t.decision)}
    ${opinion(t)}
    <div class="muted">${esc(t.reviewer?.name)} · ${esc(fmtDate(t.answeredAt))}</div>`;
}

/** Motivos do veto no topo do formulário de edição e reenvio. */
export function vetoNotice(t) {
  if (t?.decision !== 'VETOED') return '';
  return `<div class="notice bad"><b>Vetado no ticket #${t.id}</b>${opinion(t)}</div>`;
}

/** Condicionantes de uso de um agente liberado (aparecem para todos). */
export function conditionsNotice(t) {
  if (!t?.conditions) return '';
  return `<div class="notice warn"><b>Condicionantes de uso:</b> ${esc(t.conditions)}</div>`;
}

/** Dados do agente: departamento, modelo, quem solicitou, o arquivo .md (com download) e as instruções. */
export function agentDetails(a) {
  return `<div class="detail">
      <div><small>Departamento</small>${esc(DEPARTMENTS[a.department] || a.department)}</div>
      <div><small>Modelo homologado</small>${esc(a.model.name)} · ${esc(a.model.site)}</div>
      <div><small>Solicitado por</small>${esc(a.owner.name)}</div>
      <div><small>Arquivo de instruções</small>
        <button class="textbtn file" type="button" data-download-md>⤓ ${esc(a.instructionsFileName)}</button></div>
      <div class="full"><small>O que o agente faz</small>${esc(a.description)}</div>
    </div>
    <small class="label">Conteúdo do arquivo .md</small>
    <pre class="instructions">${esc(a.instructions)}</pre>`;
}

/** Liga o botão de download do .md dentro de um diálogo aberto. */
export function wireDownload(dialog, agent) {
  dialog.querySelectorAll('[data-download-md]').forEach((button) => button.addEventListener('click',
    () => downloadText(agent.instructionsFileName, `${agent.instructions}\n`)));
}

/**
 * Trilha de auditoria do agente: cada solicitação (quem pediu e quando, com o prazo) e a resposta (decisão, quem
 * revisou, quando e se foi no prazo), da primeira à última.
 */
export function historyTimeline(history, ownerName) {
  if (!history?.length) return '';
  return `<small class="label">Histórico de solicitações e pareceres</small>
    <ol class="timeline">${history.map((t, i) => `
      <li>
        <div class="when"><b>${i === 0 ? 'Solicitação' : 'Reenvio'} · ticket #${t.id}</b>
          <span class="muted">${esc(fmtDate(t.openedAt))} por ${esc(ownerName)} · prazo ${esc(fmtDate(t.dueAt))}</span></div>
        ${t.decision ? `<div class="answer">${decisionPill(t.decision)} ${slaPill(t)}
            <span class="muted">${esc(t.reviewer?.name)} · ${esc(fmtDate(t.answeredAt))}</span>
            ${opinion(t)}
            ${t.decision === 'VETOED' ? `<div class="muted">${t.allowResubmission ? 'Nova revisão permitida.' : 'Sem nova revisão.'}</div>` : ''}
          </div>` : `<div class="answer">${decisionPill(null)} ${slaPill(t)}</div>`}
      </li>`).join('')}
    </ol>`;
}

/** Abre os detalhes do agente (dados, .md, condicionantes e trilha). */
export async function viewAgent(agent, extra = '') {
  const history = await api.get(`/agents/v1/${agent.id}/history`);
  const promise = openDialog({
    title: esc(agent.name),
    wide: true,
    cancelLabel: 'Fechar',
    body: `<div class="row">${statusRow(agent)}</div>
      ${conditionsNotice(agent.status === 'APPROVED' ? agent.lastTicket : null)}
      ${agentDetails(agent)}
      ${historyTimeline(history, agent.owner.name)}${extra}`,
  });
  wireDownload(document.querySelector('dialog:last-of-type'), agent);
  return promise;
}

const statusRow = (agent) => {
  const labels = { IN_REVIEW: ['Em revisão', 'amber'], APPROVED: ['✓ Liberado para todos', 'green'], VETOED: ['Vetado', 'red'] };
  const [text, tone] = labels[agent.status] || [agent.status, ''];
  return `<span class="pill ${tone}">${text}</span>${departmentTag(agent.department)}`;
};

/** Histórico de tickets respondidos (revisor e usuário). */
export function answeredTicketsTable(tickets, shown) {
  if (!tickets.length) return empty('Nenhum ticket respondido encontrado.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Ticket</th><th>Agente</th><th>Decisão</th><th>Parecer</th><th>Revisor</th><th>SLA</th></tr></thead>
    <tbody>${tickets.slice(0, shown).map((t) => `<tr>
      <td><b>#${t.id}</b><br><span class="muted">${esc(fmtDate(t.openedAt))}</span></td>
      <td><strong>${esc(t.agent.name)}</strong><br>${departmentTag(t.agent.department)}
        <span class="muted">${esc(t.agent.owner.name)}</span></td>
      <td>${decisionPill(t.decision)}${t.decision === 'VETOED'
        ? `<br><span class="muted">${t.allowResubmission ? 'Nova revisão permitida' : 'Sem nova revisão'}</span>` : ''}</td>
      <td class="wraptext">${t.opinion || t.reasons?.length || t.conditions ? opinion(t) : '<span class="muted">—</span>'}</td>
      <td>${esc(t.reviewer?.name)}<br><span class="muted">${esc(fmtDate(t.answeredAt))}</span></td>
      <td>${slaPill(t)}</td>
    </tr>`).join('')}</tbody></table></div>${moreButton(tickets.length, shown)}`;
}

/**
 * Diálogo do revisor: favorável (liberado para todos), favorável com condicionantes (liberado, com as condições de
 * uso obrigatórias) ou vetado (motivos do NIST AI RMF e justificativa no parecer). Resolve com o ticket
 * respondido, ou null se cancelado.
 */
export async function reviewTicket(ticket) {
  const agent = ticket.agent;
  const history = (await api.get(`/agents/v1/${agent.id}/history`)).filter((t) => t.id !== ticket.id);
  const promise = openDialog({
    title: `Ticket #${ticket.id} · ${esc(agent.name)}`,
    wide: true,
    body: `<div class="row">${slaPill(ticket)}<span class="muted">Aberto em ${esc(fmtDate(ticket.openedAt))} ·
        prazo ${esc(fmtDate(ticket.dueAt))}</span></div>
      ${agentDetails(agent)}
      ${historyTimeline(history, agent.owner.name)}
      <fieldset class="decision three">
        <legend>Decisão *</legend>
        <label class="option"><input type="radio" name="decision" value="APPROVED" required>
          <span><b>Favorável</b><br><span class="hint">Liberado para todos os usuários.</span></span></label>
        <label class="option"><input type="radio" name="decision" value="APPROVED_WITH_CONDITIONS">
          <span><b>Favorável com condicionantes</b><br><span class="hint">Liberado, só nas condições de uso que você descrever.</span></span></label>
        <label class="option"><input type="radio" name="decision" value="VETOED">
          <span><b>Vetar</b><br><span class="hint">Não é liberado. Marque os motivos e justifique.</span></span></label>
      </fieldset>
      <fieldset class="decision" id="t-reasons" hidden>
        <legend>Motivos do veto * <small>(NIST AI RMF; marque um ou mais)</small></legend>
        ${REASONS.map(([code, label, nist, hint]) => `<label class="option">
          <input type="checkbox" name="reasons" value="${code}">
          <span><b>${esc(label)}</b><br><span class="hint">${esc(hint)}${nist ? ` NIST: ${esc(nist)}.` : ''}</span></span>
        </label>`).join('')}
      </fieldset>
      <div id="t-conditions-row" hidden>
        <label for="t-conditions">Condicionantes * <small>(em que condições o agente pode ser usado)</small></label>
        <textarea id="t-conditions" name="conditions" maxlength="1000" rows="2"
          placeholder="Ex.: usar só com dados internos; revisão humana antes de enviar respostas para fora."></textarea>
      </div>
      <label for="t-opinion">Parecer <small id="t-opinion-hint">(justificativa da decisão; opcional no favorável)</small></label>
      <textarea id="t-opinion" name="opinion" maxlength="1000" rows="3"></textarea>
      <label class="check" id="t-allow-row" hidden><input type="checkbox" name="allowResubmission">
        Permitir que o usuário edite e envie para nova revisão</label>`,
    actions: [{
      label: 'Registrar parecer',
      value: 'answer',
      run: (form) => {
        const decision = form.elements.namedItem('decision').value;
        if (!decision) throw new Error('Escolha a decisão.');
        const reasons = [...form.querySelectorAll('input[name="reasons"]:checked')].map((input) => input.value);
        if (decision === 'VETOED' && !reasons.length) throw new Error('Marque pelo menos um motivo do veto.');
        return api.post(`/tickets/v1/${ticket.id}/answer`, {
          decision,
          reasons: decision === 'VETOED' ? reasons : [],
          opinion: form.elements.namedItem('opinion').value.trim() || null,
          conditions: decision === 'APPROVED_WITH_CONDITIONS'
            ? form.elements.namedItem('conditions').value.trim() || null : null,
          allowResubmission: decision === 'VETOED' && form.elements.namedItem('allowResubmission').checked,
        });
      },
    }],
  });
  const dialog = document.querySelector('dialog:last-of-type');
  wireDownload(dialog, agent);
  dialog.querySelectorAll('input[name="decision"]').forEach((radio) => radio.addEventListener('change', () => {
    const veto = radio.value === 'VETOED';
    const conditions = radio.value === 'APPROVED_WITH_CONDITIONS';
    $('#t-reasons', dialog).hidden = !veto;
    $('#t-allow-row', dialog).hidden = !veto;
    $('#t-conditions-row', dialog).hidden = !conditions;
    $('#t-conditions', dialog).required = conditions;
    $('#t-opinion', dialog).required = veto;
    $('#t-opinion-hint', dialog).textContent = veto
      ? '(obrigatório no veto: justifique para quem solicitou)'
      : '(justificativa da decisão; opcional no favorável)';
  }));
  return promise;
}
