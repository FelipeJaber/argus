import { auth } from '../api.js';
import { $, brand, esc } from '../ui.js';

/**
 * Tela de login: painel institucional à esquerda, formulário à direita (protótipo + identidade visual).
 * Duas etapas: e-mail e senha; depois, com o MFA ligado, o código de 6 dígitos enviado por e-mail.
 */
export default function renderLogin(root, { onLogin }) {
  root.innerHTML = `
    <main class="login">
      <section class="login-left" aria-hidden="true">
        ${brand}
        <div>
          <span class="eyebrow">Inteligência com responsabilidade</span>
          <h1>O potencial da IA.<br>O controle da<br>sua empresa.</h1>
          <p>Usuários solicitam a liberação dos seus agentes. Revisores dão o parecer antes de liberar para toda a empresa.</p>
          <div class="orbit">
            <span class="brand-mark">◈</span>
            <span class="sat s1">⌘</span><span class="sat s2">✎</span><span class="sat s3">✓</span>
          </div>
        </div>
        <div class="row">
          <span class="pill on-dark">✓ Agentes revisados</span>
          <span class="login-tag">Acesso controlado. Uso rastreável.</span>
        </div>
      </section>
      <section class="login-right">
        <div class="login-box">
          <div class="mobilebrand">${brand}</div>
          <span class="pill">Governança de IA</span>
          <div id="step"></div>
          <div class="login-foot">
            Projeto acadêmico • Engenharia de Software<br>
            Breno Cardoso Vieira · Karen Quézia Oliveira<br>
            Felipe Jaber Andrade · Marya Laura Menezes
          </div>
        </div>
      </section>
    </main>`;

  const step = $('#step', root);
  let credentials = null;

  const passwordStep = (message = '') => {
    step.innerHTML = `
      <h1>Bem-vindo de volta.</h1>
      <p class="muted">Acesse o ambiente de governança de agentes.</p>
      <form id="loginform" novalidate>
        <label for="email">E-mail corporativo</label>
        <input id="email" name="email" type="email" required autocomplete="username" autofocus
          value="${esc(credentials?.email)}">
        <label for="password">Senha</label>
        <div class="password">
          <input id="password" name="password" type="password" required autocomplete="current-password">
          <button type="button" class="reveal" id="reveal" aria-controls="password" aria-pressed="false">Mostrar</button>
        </div>
        <div id="login-error" class="form-error" role="alert" aria-live="assertive">${esc(message)}</div>
        <button class="btn" type="submit" id="submit">Entrar no ambiente <span aria-hidden="true">→</span></button>
      </form>
      <p class="hint">Depois da senha, enviamos um código de acesso para o seu e-mail. Após várias tentativas sem
        sucesso, o acesso fica bloqueado por alguns minutos.</p>`;

    const form = $('#loginform', step);
    const email = form.elements.namedItem('email');
    const password = form.elements.namedItem('password');
    if (credentials?.email) password.focus();

    const setError = (text, field) => {
      $('#login-error', step).textContent = text || '';
      for (const input of [email, password]) {
        if (text && (!field || input.name === field)) input.setAttribute('aria-invalid', 'true');
        else input.removeAttribute('aria-invalid');
      }
    };

    form.addEventListener('submit', async (event) => {
      event.preventDefault();
      if (!email.value.trim() || !email.checkValidity()) { setError('Informe um e-mail válido.', 'email'); email.focus(); return; }
      if (!password.value) { setError('Informe a senha.', 'password'); password.focus(); return; }

      const button = $('#submit', step);
      const label = button.innerHTML;
      button.disabled = true;
      button.textContent = 'Entrando…';
      setError('');
      credentials = { email: email.value.trim(), password: password.value };
      try {
        await signIn();
      } catch (error) {
        credentials = { email: credentials.email };
        setError(error.message, ['ACCOUNT_LOCKED', 'RATE_LIMITED'].includes(error.code) ? null : 'password');
        password.value = '';
        password.focus();
        button.disabled = false;
        button.innerHTML = label;
      }
    });

    $('#reveal', step).addEventListener('click', (event) => {
      const show = password.type === 'password';
      password.type = show ? 'text' : 'password';
      event.currentTarget.textContent = show ? 'Ocultar' : 'Mostrar';
      event.currentTarget.setAttribute('aria-pressed', String(show));
      password.focus();
    });
  };

  /** Confere a senha; com MFA, vai para a etapa do código. */
  const signIn = async () => {
    const result = await auth.login(credentials.email, credentials.password);
    if (result.user) {
      credentials = null;
      onLogin(result.user);
    } else {
      codeStep(result.challenge);
    }
  };

  const codeStep = (challenge, notice = '') => {
    const minutes = Math.max(1, Math.round((new Date(challenge.expiresAt) - Date.now()) / 60000));
    step.innerHTML = `
      <h1>Confirme que é você.</h1>
      <p class="muted">Enviamos um código de 6 dígitos para <b>${esc(challenge.sentTo)}</b>. Ele vale ${minutes} minutos.</p>
      ${challenge.delivery === 'LOG' ? `<div class="notice">Ambiente de desenvolvimento sem servidor de e-mail: o
        código aparece no console da aplicação, na linha <b>[MFA DEV]</b>.</div>` : ''}
      <form id="codeform" novalidate>
        <label for="code">Código de acesso</label>
        <input id="code" name="code" class="code" inputmode="numeric" autocomplete="one-time-code" maxlength="6"
          pattern="[0-9]{6}" required autofocus placeholder="000000">
        <div id="code-error" class="form-error" role="alert" aria-live="assertive">${esc(notice)}</div>
        <button class="btn" type="submit" id="confirm">Confirmar e entrar <span aria-hidden="true">→</span></button>
      </form>
      <div class="row between code-actions">
        <button class="textbtn" type="button" id="back">← Voltar</button>
        <button class="textbtn" type="button" id="resend">Enviar outro código</button>
      </div>`;

    const form = $('#codeform', step);
    const code = form.elements.namedItem('code');
    const setError = (text) => {
      $('#code-error', step).textContent = text || '';
      if (text) code.setAttribute('aria-invalid', 'true'); else code.removeAttribute('aria-invalid');
    };
    code.addEventListener('input', () => { code.value = code.value.replace(/\D/g, '').slice(0, 6); });

    form.addEventListener('submit', async (event) => {
      event.preventDefault();
      if (!/^\d{6}$/.test(code.value)) { setError('Digite os 6 dígitos do código.'); code.focus(); return; }
      const button = $('#confirm', step);
      button.disabled = true;
      setError('');
      try {
        const user = await auth.verify(challenge.challengeId, code.value);
        credentials = null;
        onLogin(user);
      } catch (error) {
        if (error.code === 'MFA_CODE_EXPIRED' || error.code === 'ACCOUNT_LOCKED') {
          credentials = { email: credentials?.email };
          passwordStep(error.message);
          return;
        }
        setError(error.message);
        code.value = '';
        code.focus();
        button.disabled = false;
      }
    });

    $('#back', step).addEventListener('click', () => {
      credentials = { email: credentials?.email };
      passwordStep();
    });
    $('#resend', step).addEventListener('click', async (event) => {
      event.currentTarget.disabled = true;
      try {
        const result = await auth.login(credentials.email, credentials.password);
        if (result.user) onLogin(result.user); else codeStep(result.challenge, '');
      } catch (error) {
        setError(error.message);
        event.currentTarget.disabled = false;
      }
    });
  };

  passwordStep();
}
