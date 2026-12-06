// Utilitários de interface compartilhados pelas telas.

export const $ = (selector, root = document) => root.querySelector(selector);

/** Escapa texto vindo da API antes de virar HTML (proteção contra XSS). */
export const esc = (value) => String(value ?? '').replace(/[&<>"']/g, (c) => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
}[c]));

export const brand = '<div class="brand"><span class="brand-mark">◈</span>argus<span class="brand-ai">AI</span></div>';

export const ROLES = { USER: 'Usuário', REVIEWER: 'Revisor', ADMIN: 'Administrador' };
const PILLS = {
  // status do agente
  IN_REVIEW: ['Em revisão', 'amber'],
  APPROVED: ['✓ Liberado', 'green'],
  VETOED: ['Vetado', 'red'],
  // decisão do ticket (parecer do revisor)
  TICKET_APPROVED: ['✓ Favorável', 'green'],
  TICKET_APPROVED_WITH_CONDITIONS: ['✓ Favorável com condicionantes', 'green'],
  TICKET_VETOED: ['✕ Vetado', 'red'],
  TICKET_OPEN: ['Aguardando revisão', 'amber'],
  // cadastro do usuário
  USER_ACTIVE: ['Ativo', 'green'],
  USER_INACTIVE: ['Encerrado', 'red'],
};

/** Pill de status: a cor vem sempre acompanhada do texto (orientação da identidade visual). */
export const statusPill = (status) => {
  const [text, tone] = PILLS[status] || [status, ''];
  return `<span class="pill ${tone}">${esc(text)}</span>`;
};

export const decisionPill = (decision) => statusPill(decision ? `TICKET_${decision}` : 'TICKET_OPEN');

/** Rótulos das decisões, na nomenclatura da governança. */
export const DECISIONS = {
  APPROVED: 'Favorável',
  APPROVED_WITH_CONDITIONS: 'Favorável com condicionantes',
  VETOED: 'Vetado',
};

/** Departamentos (enum Department da API), na ordem em que aparecem nos filtros. */
export const DEPARTMENTS = {
  GENERAL: 'Uso geral',
  HR: 'Recursos Humanos',
  TECHNOLOGY: 'Tecnologia',
  FINANCE: 'Financeiro',
  LEGAL: 'Jurídico',
  SALES: 'Comercial',
  MARKETING: 'Marketing e Comunicação',
  CUSTOMER_SERVICE: 'Atendimento',
  OPERATIONS: 'Operações',
};
export const departmentTag = (code) => `<span class="pill neutral">${esc(DEPARTMENTS[code] || code)}</span>`;

const HOUR = 60 * 60 * 1000;
const DAY = 24 * HOUR;
const plural = (n, one, many) => `${n} ${n === 1 ? one : many}`;

/**
 * Prazo de resposta (SLA) de um ticket. Aberto: quanto falta ou há quanto está atrasado. Respondido: se foi no
 * prazo. A cor vem sempre com o texto.
 */
export function slaPill(t) {
  if (!t) return '';
  if (t.decision) {
    return t.slaBreached ? '<span class="pill red">Fora do SLA</span>' : '<span class="pill green">No prazo</span>';
  }
  const left = new Date(t.dueAt) - Date.now();
  // Menos de um dia: em horas ("Atrasado há 7 horas" em vez de arredondar para "1 dia").
  const span = (ms) => (Math.abs(ms) < DAY
    ? plural(Math.max(1, Math.floor(Math.abs(ms) / HOUR)), 'hora', 'horas')
    : plural(Math.floor(Math.abs(ms) / DAY), 'dia', 'dias'));
  if (left < 0) return `<span class="pill red">Atrasado há ${span(left)}</span>`;
  return `<span class="pill ${left < 2 * DAY ? 'amber' : 'neutral'}">Vence em ${span(left)}</span>`;
}

/** Normaliza para busca: minúsculas e sem acentos ("Leitura de Documento" acha "leitura de documento"). */
export const normalize = (text) => String(text ?? '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

/** Oferece um texto para download (ex.: o arquivo .md de um agente). */
export function downloadText(fileName, text, type = 'text/markdown') {
  const url = URL.createObjectURL(new Blob([text], { type: `${type};charset=utf-8` }));
  const link = Object.assign(document.createElement('a'), { href: url, download: fileName });
  document.body.append(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/**
 * Motivos de veto, na ordem das características de IA confiável do NIST AI RMF 1.0 (o enum ReviewReason da API):
 * [código, rótulo, característica no NIST, o que significa na prática].
 */
export const REASONS = [
  ['RELIABILITY', 'Validade e confiabilidade', 'Valid and Reliable', 'Resultados sem validação ou pouco confiáveis.'],
  ['SAFETY', 'Risco de dano', 'Safe', 'Pode causar dano ou decidir algo crítico sem supervisão humana.'],
  ['SECURITY', 'Segurança e resiliência', 'Secure and Resilient', 'Risco de vazamento, invasão ou uso indevido de credenciais.'],
  ['TRANSPARENCY', 'Transparência e responsabilização', 'Accountable and Transparent', 'Autoria, finalidade ou responsável pouco claros.'],
  ['EXPLAINABILITY', 'Explicabilidade', 'Explainable and Interpretable', 'Não dá para entender ou justificar as respostas.'],
  ['PRIVACY', 'Privacidade e LGPD', 'Privacy-Enhanced', 'Expõe ou usa dados pessoais sem necessidade.'],
  ['FAIRNESS', 'Viés e discriminação', 'Fair, with Harmful Bias Managed', 'Pode tratar pessoas ou grupos de forma injusta.'],
  ['OTHER', 'Outro', null, 'Descreva na explicação.'],
];
const REASON_BY_CODE = Object.fromEntries(REASONS.map((r) => [r[0], r]));

/** Etiquetas com os motivos do veto; o nome da característica no NIST aparece ao passar o mouse. */
export const reasonTags = (reasons) => (reasons?.length
  ? `<span class="tags">${reasons.map((code) => {
    const [, label, nist] = REASON_BY_CODE[code] || [code, code];
    return `<span class="pill red" ${nist ? `title="NIST AI RMF: ${esc(nist)}"` : ''}>${esc(label)}</span>`;
  }).join('')}</span>`
  : '');

const dateFormat = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
export const fmtDate = (iso) => (iso ? dateFormat.format(new Date(iso)) : '—');
/** O acesso pela própria máquina chega como 127.0.0.1 ou ::1 (às vezes por extenso, 0:0:0:0:0:0:0:1). */
export const fmtIp = (address) => {
  if (!address) return '—';
  return /^(127\.0\.0\.1|::1|0:0:0:0:0:0:0:1)$/.test(address) ? 'localhost' : address;
};
export const firstName = (name) => String(name || '').trim().split(/\s+/)[0];
export const initials = (name) => String(name || '?').trim().split(/\s+/).map((p) => p[0]).slice(0, 2).join('').toUpperCase();

/** Lista longa: mostra {@code shown} itens e um botão para ver mais (o restante continua na busca). */
export function moreButton(total, shown) {
  if (total <= shown) return '';
  return `<div class="more"><button class="btn light sm" type="button" data-action="more">Mostrar mais
    (${total - shown} restantes)</button></div>`;
}

export function head(kicker, title, description, action = '') {
  return `<div class="pagehead"><div><div class="eyebrow muted">${kicker}</div><h1>${title}</h1><p>${description}</p></div>${action}</div>`;
}

/** A mesma regra da API (@StrongPassword). */
export const PASSWORD_RULE = 'Pelo menos 8 caracteres, com letras e números.';

/** Campo de senha com o botão "Mostrar/Ocultar". */
export function passwordField(id, name, label, { autocomplete = 'new-password', hint = '', minlength = 8 } = {}) {
  return `<div>
      <label for="${id}">${label}</label>
      <div class="password">
        <input id="${id}" name="${name}" type="password" required ${minlength ? `minlength="${minlength}"` : ''}
          maxlength="72" autocomplete="${autocomplete}">
        <button type="button" class="reveal" data-reveal aria-controls="${id}" aria-pressed="false">Mostrar</button>
      </div>
      ${hint ? `<p class="hint">${hint}</p>` : ''}
    </div>`;
}

// O listener fica no documento: os campos de senha são criados depois (telas e diálogos).
document.addEventListener('click', (event) => {
  const button = event.target.closest('[data-reveal]');
  if (!button) return;
  const input = document.getElementById(button.getAttribute('aria-controls'));
  const show = input.type === 'password';
  input.type = show ? 'text' : 'password';
  button.textContent = show ? 'Ocultar' : 'Mostrar';
  button.setAttribute('aria-pressed', String(show));
  input.focus();
});

let toastTimer;
export function toast(message, kind = 'info') {
  const el = $('#toast');
  el.textContent = message;
  el.className = `show ${kind === 'error' ? 'error' : ''}`;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.className = ''; }, 4000);
}

/** Mostra o erro ao usuário (sessão expirada já é tratada pelo app, que volta ao login). */
export function showError(error) {
  if (error?.code === 'SESSION_EXPIRED') return;
  if (!error?.status || error.status >= 500) console.error(error);
  toast(error?.message || 'Ocorreu um erro inesperado.', 'error');
}

/**
 * Abre um diálogo com formulário. Cada ação tem {label, value, kind, run(form)}; se run lançar erro, a mensagem
 * aparece dentro do diálogo e ele continua aberto. Retorna o valor de run ou null se cancelado.
 */
export function openDialog({ title, body, actions = [], cancelLabel = 'Cancelar', wide = false }) {
  return new Promise((resolve) => {
    const el = document.createElement('dialog');
    if (wide) el.className = 'wide';
    el.innerHTML = `<form method="dialog" novalidate>
        <h2>${title}</h2>
        <div class="dialog-body">${body}</div>
        <div class="form-error" role="alert"></div>
        <div class="dialogactions">
          <button type="button" class="btn light" data-cancel>${cancelLabel}</button>
          ${actions.map((a) => `<button type="submit" class="btn ${a.kind || ''}" value="${a.value}">${a.label}</button>`).join('')}
        </div>
      </form>`;
    document.body.append(el);
    const form = $('form', el);
    const errorBox = $('.form-error', el);
    let result = null;

    el.addEventListener('close', () => { el.remove(); resolve(result); });
    $('[data-cancel]', el).addEventListener('click', () => el.close());
    form.addEventListener('submit', async (event) => {
      event.preventDefault();
      const action = actions.find((a) => a.value === event.submitter?.value);
      if (!action) return;
      errorBox.textContent = '';
      if (action.validate !== false && !form.reportValidity()) return;
      const buttons = [...el.querySelectorAll('button')];
      buttons.forEach((b) => { b.disabled = true; });
      try {
        result = (await action.run(form)) ?? true;
        el.close();
      } catch (error) {
        if (error?.code === 'SESSION_EXPIRED') { el.close(); return; }
        errorBox.textContent = error?.message || 'Não foi possível concluir.';
      } finally {
        buttons.forEach((b) => { b.disabled = false; });
      }
    });
    el.showModal();
  });
}
