import { api } from '../api.js';
import { $, PASSWORD_RULE, ROLES, esc, fmtDate, head, initials, passwordField, toast } from '../ui.js';

/**
 * Configurações da conta (todos os perfis): os dados de acesso e a troca da própria senha. Ao trocar, as sessões
 * em outros dispositivos caem e esta continua.
 */
export default {
  title: 'Configurações',

  async render(el) {
    const me = await api.get('/auth/v1/me');

    el.innerHTML = head('CONTA', 'Configurações', 'Seus dados de acesso e a sua senha.') + `
      <div class="settings">
        <section class="panel">
          <h2>Seus dados</h2>
          <div class="person big">
            <span class="avatar">${esc(initials(me.name))}</span>
            <span><strong>${esc(me.name)}</strong><br><span class="muted">${esc(me.email)}</span></span>
          </div>
          <div class="detail">
            <div><small>Perfil</small>${esc(ROLES[me.role] || me.role)}</div>
            <div><small>Cadastrado em</small>${esc(fmtDate(me.createdAt))}</div>
          </div>
          <p class="hint">Para mudar o nome, o e-mail ou o perfil, fale com o administrador do Argus.</p>
        </section>

        <form class="panel" id="password-form" novalidate>
          <h2>Alterar senha</h2>
          ${passwordField('s-current', 'currentPassword', 'Senha atual *', { autocomplete: 'current-password', minlength: 0 })}
          ${passwordField('s-new', 'newPassword', 'Nova senha *', { hint: PASSWORD_RULE })}
          ${passwordField('s-confirm', 'confirmPassword', 'Confirme a nova senha *')}
          <div class="form-error" role="alert"></div>
          <div class="formactions"><button class="btn" type="submit">Salvar nova senha</button></div>
          <p class="hint">Ao trocar a senha, as sessões abertas em outros dispositivos são encerradas. Esta continua aberta.</p>
        </form>
      </div>`;

    const form = $('#password-form', el);
    const errorBox = $('.form-error', form);
    const field = (name) => form.elements.namedItem(name);

    form.addEventListener('submit', async (event) => {
      event.preventDefault();
      errorBox.textContent = '';
      if (!form.reportValidity()) return;
      if (field('newPassword').value !== field('confirmPassword').value) {
        errorBox.textContent = 'A confirmação não confere com a nova senha.';
        field('confirmPassword').focus();
        return;
      }

      const button = $('button[type=submit]', form);
      button.disabled = true;
      try {
        await api.post('/auth/v1/password', {
          currentPassword: field('currentPassword').value,
          newPassword: field('newPassword').value,
        });
        form.reset();
        form.querySelectorAll('[data-reveal]').forEach((reveal) => {
          document.getElementById(reveal.getAttribute('aria-controls')).type = 'password';
          reveal.textContent = 'Mostrar';
          reveal.setAttribute('aria-pressed', 'false');
        });
        toast('Senha alterada. As sessões em outros dispositivos foram encerradas.');
      } catch (error) {
        if (error?.code === 'SESSION_EXPIRED') return;
        errorBox.textContent = error?.message || 'Não foi possível trocar a senha.';
        if (error?.code === 'INVALID_CURRENT_PASSWORD') field('currentPassword').focus();
      } finally {
        button.disabled = false;
      }
    });
  },
};
