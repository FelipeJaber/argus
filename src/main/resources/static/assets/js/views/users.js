import { api } from '../api.js';
import {
  $, PASSWORD_RULE, ROLES, esc, fmtDate, head, initials, normalize, openDialog, passwordField, showError, statusPill,
  toast,
} from '../ui.js';

/**
 * Usuários (só o administrador): disponibiliza novos cadastros e encerra ou reativa os existentes. Encerrar não
 * apaga nada: a pessoa não entra mais, as sessões dela caem na hora e o histórico continua. Para limpar a base,
 * quem nunca entrou e não tem histórico pode ser excluído de vez.
 */
export default {
  title: 'Usuários',

  async render(el, { user: me }) {
    const tabs = [['active', 'Ativos'], ['never', 'Nunca entraram'], ['inactive', 'Encerrados']];
    let tab = 'active';
    let users = [];

    el.innerHTML = head('ADMINISTRAÇÃO', 'Usuários',
      'Disponibilize o acesso de quem vai usar o Argus e encerre os cadastros de quem não deve mais entrar.',
      '<button class="btn" type="button" data-action="new">+ Novo cadastro</button>') + `
      <div class="panel">
        <div class="chips" role="tablist">
          ${tabs.map(([id, text], i) => `<button type="button" class="chip ${i === 0 ? 'active' : ''}" role="tab"
            aria-selected="${i === 0}" data-tab="${id}">${text}<span class="count neutral" data-count="${id}"></span></button>`).join('')}
        </div>
        <div class="toolbar">
          <input type="search" id="q" placeholder="Buscar por nome ou e-mail" aria-label="Buscar usuários">
        </div>
        <div id="list"></div>
      </div>`;

    const selectTab = (id) => {
      tab = id;
      el.querySelectorAll('[data-tab]').forEach((c) => {
        c.classList.toggle('active', c.dataset.tab === id);
        c.setAttribute('aria-selected', String(c.dataset.tab === id));
      });
    };

    const groups = {
      active: [(u) => u.active, 'Nenhum cadastro ativo encontrado.'],
      never: [(u) => !u.lastLoginAt, 'Todos os cadastros já entraram no Argus.'],
      inactive: [(u) => !u.active, 'Nenhum cadastro encerrado encontrado.'],
    };
    const draw = () => {
      for (const [id, [test]] of Object.entries(groups)) {
        const n = users.filter(test).length;
        $(`[data-count="${id}"]`, el).textContent = n ? String(n) : '';
      }
      const query = normalize($('#q', el).value.trim());
      const [test, emptyText] = groups[tab];
      const shown = users.filter((u) => test(u) && (!query || normalize(`${u.name} ${u.email}`).includes(query)));
      $('#list', el).innerHTML = (tab === 'never' ? `<p class="hint">Quem nunca entrou e não tem histórico (agentes,
          pareceres ou modelos registrados) pode ser excluído de vez. Os demais cadastros são encerrados.</p>` : '')
        + usersTable(shown, me, emptyText);
    };
    $('#q', el).addEventListener('input', draw);

    const load = async () => {
      users = await api.get('/users/v1');
      draw();
    };

    el.addEventListener('click', async (event) => {
      const chip = event.target.closest('[data-tab]');
      if (chip) {
        selectTab(chip.dataset.tab);
        draw();
        return;
      }
      const button = event.target.closest('[data-action]');
      if (!button) return;
      const { action, id } = button.dataset;
      const target = users.find((u) => u.id === id);

      if (action === 'new') {
        const created = await userForm();
        if (created) {
          toast(`Cadastro de ${created.name} disponibilizado. Passe a senha inicial para a pessoa.`);
          selectTab('active');
          await load().catch(showError);
        }
      }
      if (action === 'deactivate') {
        const done = await openDialog({
          title: `Encerrar o cadastro de ${esc(target.name)}?`,
          body: `<p><b>${esc(target.name)}</b> (${esc(target.email)}) não vai mais conseguir entrar no Argus, e as sessões
              abertas são encerradas na hora. Os agentes, os pareceres e a trilha de auditoria continuam no histórico.</p>
            <p class="hint">Dá para reativar o cadastro depois, na aba Encerrados.</p>`,
          actions: [{
            label: 'Encerrar cadastro', value: 'deactivate', kind: 'danger',
            run: () => api.post(`/users/v1/${target.id}/deactivate`),
          }],
        });
        if (done) {
          toast(`Cadastro de ${target.name} encerrado.`);
          await load().catch(showError);
        }
      }
      if (action === 'delete') {
        const done = await openDialog({
          title: `Excluir o cadastro de ${esc(target.name)}?`,
          body: `<p><b>${esc(target.name)}</b> (${esc(target.email)}) nunca entrou no Argus. O cadastro é apagado de vez
              e não dá para desfazer.</p>
            <p class="hint">A exclusão fica registrada na trilha de auditoria. Se a pessoa ainda for usar o Argus,
              cadastre de novo depois.</p>`,
          actions: [{
            label: 'Excluir cadastro', value: 'delete', kind: 'danger',
            run: () => api.delete(`/users/v1/${target.id}`),
          }],
        });
        if (done) {
          toast(`Cadastro de ${target.name} excluído.`);
          await load().catch(showError);
        }
      }
      if (action === 'activate') {
        const done = await openDialog({
          title: `Reativar o cadastro de ${esc(target.name)}?`,
          body: `<p><b>${esc(target.name)}</b> volta a entrar no Argus como ${esc(ROLES[target.role] || target.role)},
            com a mesma senha de antes.</p>`,
          actions: [{ label: 'Reativar', value: 'activate', run: () => api.post(`/users/v1/${target.id}/activate`) }],
        });
        if (done) {
          toast(`Cadastro de ${target.name} reativado.`);
          await load().catch(showError);
        }
      }
    });

    await load();
  },
};

// --- tabela ---

function usersTable(users, me, emptyText) {
  if (!users.length) return `<div class="empty">${emptyText}</div>`;
  return `<div class="tablewrap"><table class="users">
    <thead><tr><th>Pessoa</th><th>Perfil</th><th>Status</th><th>Último acesso</th><th>Cadastrado em</th><th>Ação</th></tr></thead>
    <tbody>${users.map((u) => `<tr>
      <td><div class="person"><span class="avatar">${esc(initials(u.name))}</span>
        <span><strong>${esc(u.name)}</strong><br><span class="muted">${esc(u.email)}</span></span></div></td>
      <td><span class="pill">${esc(ROLES[u.role] || u.role)}</span></td>
      <td>${statusPill(u.active ? 'USER_ACTIVE' : 'USER_INACTIVE')}</td>
      <td>${u.lastLoginAt ? esc(fmtDate(u.lastLoginAt)) : '<span class="muted">Nunca entrou</span>'}</td>
      <td>${esc(fmtDate(u.createdAt))}</td>
      <td class="actions">${action(u, me)}</td>
    </tr>`).join('')}</tbody></table></div>`;
}

function action(u, me) {
  if (u.id === me.id) return '<span class="muted">Você</span>';
  return (u.active
    ? `<button class="textbtn danger" type="button" data-action="deactivate" data-id="${esc(u.id)}">Encerrar cadastro</button>`
    : `<button class="textbtn" type="button" data-action="activate" data-id="${esc(u.id)}">Reativar</button>`)
    + (u.lastLoginAt ? '' : `<button class="textbtn danger" type="button" data-action="delete" data-id="${esc(u.id)}">Excluir</button>`);
}

// --- diálogo ---

const ROLE_OPTIONS = [
  ['USER', 'Usa os agentes liberados e solicita a liberação de novos.'],
  ['REVIEWER', 'Dá o parecer sobre os agentes e registra os modelos homologados.'],
  ['ADMIN', 'Gerencia os cadastros, acompanha o painel e é o único que vê a trilha de auditoria.'],
];

function userForm() {
  return openDialog({
    title: 'Novo cadastro',
    wide: true,
    body: `
      <div class="fields">
        <div><label for="u-name">Nome completo *</label>
          <input id="u-name" name="name" required maxlength="120" autocomplete="off"></div>
        <div><label for="u-email">E-mail corporativo *</label>
          <input id="u-email" name="email" type="email" required maxlength="160" autocomplete="off"
            placeholder="nome@empresa.com.br"></div>
      </div>
      <fieldset class="decision three">
        <legend>Perfil *</legend>
        ${ROLE_OPTIONS.map(([role, hint], i) => `<label class="option">
          <input type="radio" name="role" value="${role}" required ${i === 0 ? 'checked' : ''}>
          <span><b>${ROLES[role]}</b><br><span class="hint">${hint}</span></span></label>`).join('')}
      </fieldset>
      ${passwordField('u-password', 'password', 'Senha inicial *', {
    autocomplete: 'new-password',
    hint: `${PASSWORD_RULE} Passe a senha para a pessoa por um canal seguro.`,
  })}`,
    actions: [{
      label: 'Disponibilizar acesso',
      value: 'create',
      run: (form) => {
        const value = (name) => form.elements.namedItem(name).value.trim();
        return api.post('/users/v1', {
          name: value('name'), email: value('email'), role: value('role'),
          password: form.elements.namedItem('password').value,
        });
      },
    }],
  });
}
