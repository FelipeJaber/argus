import { api } from '../api.js';
import {
  $, PASSWORD_RULE, ROLES, esc, fmtDate, fmtIp, head, initials, openDialog, passwordField, showError, toast,
} from '../ui.js';

/**
 * Configurações da conta (todos os perfis): os dados de acesso, a troca da própria senha e as sessões abertas. Ao
 * trocar a senha, as sessões em outros dispositivos caem e esta continua. Qualquer outra sessão pode ser encerrada
 * aqui (ex.: um computador esquecido logado); ela sai do Argus na hora.
 */
export default {
  title: 'Configurações',

  async render(el) {
    const me = await api.get('/auth/v1/me');

    el.innerHTML = head('CONTA', 'Configurações', 'Seus dados de acesso, a sua senha e onde a sua conta está aberta.') + `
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

        <section class="panel sessions">
          <h2>Sessões abertas</h2>
          <p class="hint">Onde a sua conta está aberta agora. Se não reconhecer um dispositivo, encerre a sessão e
            troque a senha.</p>
          <div id="sessions"><div class="loading">Carregando…</div></div>
        </section>
      </div>`;

    const sessionsBox = $('#sessions', el);
    let sessions = [];
    const loadSessions = async () => {
      sessions = await api.get('/auth/v1/sessions');
      sessionsBox.innerHTML = sessionsTable(sessions);
    };

    sessionsBox.addEventListener('click', async (event) => {
      const button = event.target.closest('[data-action="end"]');
      if (!button) return;
      const target = sessions.find((s) => s.id === button.dataset.id);
      if (!target) return;
      const name = device(target.userAgent);
      const done = await openDialog({
        title: 'Encerrar esta sessão?',
        body: `<p>A sessão do <b>${esc(name)}</b> (IP ${esc(fmtIp(target.ipAddress))}, aberta em
            ${esc(fmtDate(target.startedAt))}) sai do Argus na hora. Para voltar, será preciso entrar de novo com a
            senha e o código de acesso.</p>
          <p class="hint">Se você não reconhece este acesso, troque também a sua senha.</p>`,
        actions: [{
          label: 'Encerrar sessão', value: 'end', kind: 'danger',
          run: () => api.delete(`/auth/v1/sessions/${target.id}`),
        }],
      });
      if (done) {
        toast(`Sessão do ${name} encerrada.`);
        await loadSessions().catch(showError);
      }
    });

    loadSessions().catch((error) => {
      sessionsBox.innerHTML = '<p class="muted">Não foi possível carregar as sessões.</p>';
      showError(error);
    });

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
        await loadSessions().catch(showError);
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

function sessionsTable(list) {
  return `<div class="tablewrap"><table>
    <thead><tr><th>Dispositivo</th><th>IP</th><th>Aberta em</th><th>Última atividade</th><th></th></tr></thead>
    <tbody>${list.map((s) => `<tr>
      <td><span class="device"><span class="device-icon" aria-hidden="true">${mobile(s.userAgent) ? '▯' : '▭'}</span>
        <span><b>${esc(device(s.userAgent))}</b>${s.current ? ' <span class="pill green">Esta sessão</span>' : ''}
        <br><span class="hint">${mobile(s.userAgent) ? 'Celular' : 'Computador'}</span></span></span></td>
      <td class="muted">${esc(fmtIp(s.ipAddress))}</td>
      <td>${esc(fmtDate(s.startedAt))}</td>
      <td>${s.current ? 'Agora' : esc(fmtDate(s.lastActiveAt))}</td>
      <td class="actions">${s.current
        ? '<span class="hint">Para sair daqui, use “Sair do ambiente”.</span>'
        : `<button class="textbtn danger" type="button" data-action="end" data-id="${esc(s.id)}">Encerrar</button>`}</td>
    </tr>`).join('')}</tbody></table></div>`;
}

const mobile = (ua) => /Mobile|iPhone|iPad|Android/.test(ua || '');

/** "Chrome no Windows", a partir do User-Agent que o navegador enviou no login. */
function device(ua) {
  if (!ua) return 'Navegador desconhecido';
  const browser = [[/Edg\//, 'Edge'], [/OPR\//, 'Opera'], [/Firefox\//, 'Firefox'], [/Chrome\//, 'Chrome'],
    [/Safari\//, 'Safari'], [/curl\//i, 'curl']].find(([re]) => re.test(ua))?.[1] || 'Navegador';
  const system = [[/iPhone/, 'iPhone'], [/iPad/, 'iPad'], [/Android/, 'Android'], [/Windows/, 'Windows'],
    [/Mac OS X|Macintosh/, 'macOS'], [/CrOS/, 'ChromeOS'], [/Linux/, 'Linux']].find(([re]) => re.test(ua))?.[1];
  return system ? `${browser} no ${system}` : browser;
}
