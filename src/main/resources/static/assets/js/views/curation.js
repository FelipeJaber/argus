// Partes comuns da curadoria de agentes e de sites/modelos: a resposta do revisor, o diálogo de revisão e o
// histórico de tickets respondidos.

import { api } from '../api.js';
import { $, REASONS, decisionPill, esc, fmtDate, openDialog, reasonTags } from '../ui.js';

export const empty = (text) => `<div class="empty">${text}</div>`;

/** Parecer do revisor: motivos do veto (NIST), explicação e ressalvas. */
const opinion = (t) => `${reasonTags(t.reasons)}
  ${t.explanation ? `<div>${esc(t.explanation)}</div>` : ''}
  ${t.reservations ? `<div class="reservation">Ressalvas: ${esc(t.reservations)}</div>` : ''}`;

/** Última resposta da revisão, como aparece para quem enviou. */
export function response(t) {
  if (!t) return '<span class="muted">—</span>';
  if (!t.decision) return `<span class="muted">Ticket #${t.id} aguardando revisão</span>`;
  return `<b>Ticket #${t.id}</b> ${decisionPill(t.decision)}
    ${opinion(t)}
    <div class="muted">${esc(t.reviewer?.name)} · ${esc(fmtDate(t.answeredAt))}</div>`;
}

/** Motivos do veto no topo do formulário de edição e reenvio. */
export function vetoNotice(t) {
  if (t?.decision !== 'VETOED') return '';
  return `<div class="notice bad"><b>Vetado no ticket #${t.id}</b>${opinion(t)}</div>`;
}

/** Histórico de tickets respondidos. {@code asset} desenha a coluna do agente ou do site/modelo. */
export function answeredTicketsTable(tickets, assetLabel, asset) {
  if (!tickets.length) return empty('Nenhum ticket respondido ainda.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Ticket</th><th>${assetLabel}</th><th>Decisão</th><th>Parecer</th><th>Revisor</th></tr></thead>
    <tbody>${tickets.map((t) => `<tr>
      <td><b>#${t.id}</b></td>
      <td>${asset(t)}</td>
      <td>${decisionPill(t.decision)}${t.decision === 'VETOED'
        ? `<br><span class="muted">${t.allowResubmission ? 'Nova revisão permitida' : 'Sem nova revisão'}</span>` : ''}</td>
      <td class="wraptext">${t.explanation || t.reasons?.length ? opinion(t) : '<span class="muted">—</span>'}</td>
      <td>${esc(t.reviewer?.name)}<br><span class="muted">${esc(fmtDate(t.answeredAt))}</span></td>
    </tr>`).join('')}</tbody></table></div>`;
}

/**
 * Diálogo do revisor: validar (liberado para todos) ou vetar. Ao vetar, marca pelo menos um motivo do NIST AI RMF
 * (ou "Outro") e escreve a explicação. Resolve com o ticket respondido, ou null se cancelado.
 */
export function reviewTicket(ticket, title, details) {
  const promise = openDialog({
    title,
    wide: true,
    body: `${details}
      <fieldset class="decision">
        <legend>Decisão *</legend>
        <label class="option"><input type="radio" name="decision" value="VALIDATED" required>
          <span><b>Validar</b><br><span class="hint">Fica liberado para todos os usuários.</span></span></label>
        <label class="option"><input type="radio" name="decision" value="VETOED">
          <span><b>Vetar</b><br><span class="hint">Não é liberado. Explique o motivo.</span></span></label>
      </fieldset>
      <fieldset class="decision" id="t-reasons" hidden>
        <legend>Motivos do veto * <small>(NIST AI RMF; marque um ou mais)</small></legend>
        ${REASONS.map(([code, label, nist, hint]) => `<label class="option">
          <input type="checkbox" name="reasons" value="${code}">
          <span><b>${esc(label)}</b><br><span class="hint">${esc(hint)}${nist ? ` NIST: ${esc(nist)}.` : ''}</span></span>
        </label>`).join('')}
      </fieldset>
      <label for="t-expl">Explicação <small>(obrigatória ao vetar)</small></label>
      <textarea id="t-expl" name="explanation" maxlength="1000" rows="3"></textarea>
      <label for="t-res">Ressalvas <small>(opcional)</small></label>
      <textarea id="t-res" name="reservations" maxlength="1000" rows="2"
        placeholder="Condições de uso ou pontos de atenção"></textarea>
      <label class="check" id="t-allow-row" hidden><input type="checkbox" name="allowResubmission">
        Permitir que o usuário edite e envie para nova revisão</label>`,
    actions: [{
      label: 'Enviar resposta',
      value: 'answer',
      run: (form) => {
        const decision = form.elements.namedItem('decision').value;
        if (!decision) throw new Error('Escolha validar ou vetar.');
        const reasons = [...form.querySelectorAll('input[name="reasons"]:checked')].map((input) => input.value);
        if (decision === 'VETOED' && !reasons.length) throw new Error('Marque pelo menos um motivo do veto.');
        return api.post(`/tickets/v1/${ticket.id}/answer`, {
          decision,
          reasons: decision === 'VETOED' ? reasons : [],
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
    $('#t-reasons', dialog).hidden = !veto;
    $('#t-allow-row', dialog).hidden = !veto;
    $('#t-expl', dialog).required = veto;
  }));
  return promise;
}
