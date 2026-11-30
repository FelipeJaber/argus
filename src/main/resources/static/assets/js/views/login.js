import { auth } from '../api.js';
import { $, brand } from '../ui.js';

/** Tela de login: painel institucional à esquerda, formulário à direita (protótipo + identidade visual). */
export default function renderLogin(root, { onLogin }) {
  root.innerHTML = `
    <main class="login">
      <section class="login-left" aria-hidden="true">
        ${brand}
        <div>
          <span class="eyebrow">Inteligência com responsabilidade</span>
          <h1>O potencial da IA.<br>O controle da<br>sua empresa.</h1>
          <p>Usuários cadastram seus agentes. Revisores validam cada um antes de liberar para toda a empresa.</p>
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
          <h1>Bem-vindo de volta.</h1>
          <p class="muted">Acesse o ambiente de governança de agentes.</p>
          <form id="loginform" novalidate>
            <label for="email">E-mail corporativo</label>
            <input id="email" name="email" type="email" required autocomplete="username" autofocus>
            <label for="password">Senha</label>
            <div class="password">
              <input id="password" name="password" type="password" required autocomplete="current-password">
              <button type="button" class="reveal" id="reveal" aria-controls="password" aria-pressed="false">Mostrar</button>
            </div>
            <div id="login-error" class="form-error" role="alert" aria-live="assertive"></div>
            <button class="btn" type="submit" id="submit">Entrar no ambiente <span aria-hidden="true">→</span></button>
          </form>
          <p class="hint">Após várias tentativas sem sucesso, o acesso fica bloqueado por alguns minutos.</p>
          <div class="login-foot">
            Projeto acadêmico • Engenharia de Software<br>
            Breno Cardoso Vieira · Karen Quézia Oliveira<br>
            Felipe Jaber Andrade · Marya Laura Menezes
          </div>
        </div>
      </section>
    </main>`;

  const form = $('#loginform', root);
  const email = form.elements.namedItem('email');
  const password = form.elements.namedItem('password');

  const setError = (message, field) => {
    $('#login-error', root).textContent = message || '';
    for (const input of [email, password]) {
      if (message && (!field || input.name === field)) input.setAttribute('aria-invalid', 'true');
      else input.removeAttribute('aria-invalid');
    }
  };

  form.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (!email.value.trim() || !email.checkValidity()) { setError('Informe um e-mail válido.', 'email'); email.focus(); return; }
    if (!password.value) { setError('Informe a senha.', 'password'); password.focus(); return; }

    const button = $('#submit', root);
    const label = button.innerHTML;
    button.disabled = true;
    button.textContent = 'Entrando…';
    setError('');
    try {
      onLogin(await auth.login(email.value.trim(), password.value));
    } catch (error) {
      setError(error.message, error.code === 'ACCOUNT_LOCKED' ? null : 'password');
      password.value = '';
      password.focus();
      button.disabled = false;
      button.innerHTML = label;
    }
  });

  $('#reveal', root).addEventListener('click', (event) => {
    const show = password.type === 'password';
    password.type = show ? 'text' : 'password';
    event.currentTarget.textContent = show ? 'Ocultar' : 'Mostrar';
    event.currentTarget.setAttribute('aria-pressed', String(show));
    password.focus();
  });
}
