import { api } from '../api.js';
import { $, REASONS, downloadText, esc, fmtDate, fmtIp, head, showError } from '../ui.js';
import { empty } from './curation.js';

/** Rótulo e tom de cada ação registrada (enum AuditAction da API). */
const ACTIONS = {
  LOGIN_SUCCEEDED: ['Entrou no Argus', 'green'],
  LOGIN_FAILED: ['Falha de login', 'red'],
  MFA_FAILED: ['Código de acesso incorreto', 'red'],
  ACCOUNT_LOCKED: ['Conta bloqueada', 'red'],
  PASSWORD_CHANGED: ['Trocou a senha', 'neutral'],
  SESSION_ENDED: ['Encerrou uma sessão', 'neutral'],
  USER_CREATED: ['Cadastro criado', 'neutral'],
  USER_DEACTIVATED: ['Cadastro encerrado', 'amber'],
  USER_ACTIVATED: ['Cadastro reativado', 'neutral'],
  USER_DELETED: ['Cadastro excluído', 'amber'],
  AGENT_SUBMITTED: ['Solicitou liberação', 'neutral'],
  AGENT_RESUBMITTED: ['Reenviou para revisão', 'neutral'],
  TICKET_APPROVED: ['Parecer favorável', 'green'],
  TICKET_APPROVED_WITH_CONDITIONS: ['Favorável com condicionantes', 'green'],
  TICKET_VETOED: ['Vetou o agente', 'red'],
  MODEL_REGISTERED: ['Registrou modelo homologado', 'neutral'],
  MODEL_REMOVED: ['Retirou modelo homologado', 'amber'],
};
const CATEGORIES = [['', 'Tudo'], ['ACCESS', 'Acessos'], ['USERS', 'Cadastros'], ['AGENTS', 'Agentes e pareceres'],
  ['MODELS', 'Modelos homologados']];

const REASON_LABEL = Object.fromEntries(REASONS.map(([code, label]) => [code, label]));

/** Troca os códigos dos motivos do veto ("Motivos: [PRIVACY, SECURITY]") pelos nomes usados na tela. */
const details = (text) => String(text ?? '').replace(/Motivos: \[([A-Z_, ]+)\]/,
  (match, codes) => `Motivos: ${codes.split(/,\s*/).map((code) => REASON_LABEL[code] || code).join(', ')}`);

const actionPill = (action) => {
  const [text, tone] = ACTIONS[action] || [action, ''];
  return `<span class="pill ${tone}">${esc(text)}</span>`;
};

/**
 * Trilha de auditoria (só o administrador): quem fez o quê, sobre o quê, quando e de qual IP. Só leitura: a
 * API grava os registros na mesma transação de cada ação e não oferece como alterá-los.
 */
export default {
  title: 'Trilha de auditoria',

  async render(el) {
    let category = '';
    let page = 0;
    let result = null;

    el.innerHTML = head('ACOMPANHAMENTO', 'Trilha de auditoria',
      'Quem fez o quê e quando: acessos, cadastros, solicitações, pareceres e modelos. Os registros não podem ser alterados.',
      '<button class="btn light" type="button" data-action="csv">⤓ Exportar página (CSV)</button>') + `
      <div class="panel">
        <div class="chips" role="tablist">
          ${CATEGORIES.map(([id, text], i) => `<button type="button" class="chip ${i === 0 ? 'active' : ''}" role="tab"
            aria-selected="${i === 0}" data-category="${id}">${text}</button>`).join('')}
        </div>
        <div class="toolbar">
          <input type="search" id="q" placeholder="Buscar por pessoa, agente, ticket, e-mail ou detalhe" aria-label="Buscar na trilha">
        </div>
        <div id="list"><div class="loading">Carregando…</div></div>
      </div>`;

    const load = async () => {
      const params = new URLSearchParams({ page: String(page) });
      if (category) params.set('category', category);
      const q = $('#q', el).value.trim();
      if (q) params.set('q', q);
      result = await api.get(`/audit/v1?${params}`);
      $('#list', el).innerHTML = table(result);
    };

    let timer;
    $('#q', el).addEventListener('input', () => {
      clearTimeout(timer);
      timer = setTimeout(() => { page = 0; load().catch(showError); }, 300);
    });

    el.addEventListener('click', (event) => {
      const chip = event.target.closest('[data-category]');
      if (chip) {
        category = chip.dataset.category;
        page = 0;
        el.querySelectorAll('[data-category]').forEach((c) => {
          c.classList.toggle('active', c === chip);
          c.setAttribute('aria-selected', String(c === chip));
        });
        load().catch(showError);
        return;
      }
      const button = event.target.closest('[data-action]');
      if (!button) return;
      if (button.dataset.action === 'page') {
        page = Number(button.dataset.page);
        load().catch(showError);
      }
      if (button.dataset.action === 'csv' && result) {
        downloadText(`argus-auditoria-pagina-${result.page + 1}.csv`, csv(result.items), 'text/csv');
      }
    });

    await load();
  },
};

function table({ items, page, totalPages, totalItems }) {
  if (!items.length) return empty('Nenhum registro encontrado.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Quando</th><th>Ação</th><th>Quem</th><th>Sobre</th><th>Detalhes</th><th>IP</th></tr></thead>
    <tbody>${items.map((e) => `<tr>
      <td>${esc(fmtDate(e.occurredAt))}</td>
      <td>${actionPill(e.action)}</td>
      <td>${esc(e.actorName)}</td>
      <td class="wraptext">${esc(e.target)}</td>
      <td class="wraptext">${e.details ? esc(details(e.details)) : '<span class="muted">—</span>'}</td>
      <td class="muted">${esc(fmtIp(e.ipAddress))}</td>
    </tr>`).join('')}</tbody></table></div>
    <div class="pager">
      <span class="muted">Página ${page + 1} de ${totalPages} · ${totalItems.toLocaleString('pt-BR')} registros</span>
      <span>
        <button class="btn light sm" type="button" data-action="page" data-page="${page - 1}" ${page === 0 ? 'disabled' : ''}>← Mais recentes</button>
        <button class="btn light sm" type="button" data-action="page" data-page="${page + 1}" ${page + 1 >= totalPages ? 'disabled' : ''}>Mais antigos →</button>
      </span>
    </div>`;
}

/** CSV com separador ";" (abre direto no Excel em português). */
function csv(items) {
  const cell = (value) => `"${String(value ?? '').replace(/"/g, '""')}"`;
  const rows = items.map((e) => [e.occurredAt, ACTIONS[e.action]?.[0] || e.action, e.actorName, e.target, details(e.details),
    e.ipAddress].map(cell).join(';'));
  return `﻿${['Quando;Ação;Quem;Sobre;Detalhes;IP', ...rows].join('\r\n')}\r\n`;
}
