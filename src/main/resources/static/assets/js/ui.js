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
  VALIDATED: ['✓ Liberado', 'green'],
  VETOED: ['Vetado', 'red'],
  // decisão do ticket
  TICKET_VALIDATED: ['✓ Validado', 'green'],
  TICKET_VETOED: ['Vetado', 'red'],
  TICKET_OPEN: ['Aberto', 'amber'],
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
export const firstName = (name) => String(name || '').trim().split(/\s+/)[0];
export const initials = (name) => String(name || '?').trim().split(/\s+/).map((p) => p[0]).slice(0, 2).join('').toUpperCase();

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
