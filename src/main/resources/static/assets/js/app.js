// Ponto de entrada: restaura a sessão, desenha o layout interno (menu + topo) e troca de tela pelo hash.

import { auth } from './api.js';
import { $, ROLES, brand, esc, firstName, initials, showError, toast } from './ui.js';
import renderLogin from './views/login.js';
import agents from './views/agents.js';
import models from './views/models.js';
import users from './views/users.js';
import settings from './views/settings.js';

// Telas de cada perfil (a primeira é a inicial). O administrador só gerencia os cadastros; a API também recusa
// as telas da curadoria para ele. Configurações (trocar a própria senha) vale para todos.
const ACCOUNT = { '#/configuracoes': settings };
const CURATION = { '#/agentes': agents, '#/modelos': models, ...ACCOUNT };
const ROUTES_BY_ROLE = { USER: CURATION, REVIEWER: CURATION, ADMIN: { '#/usuarios': users, ...ACCOUNT } };
const routes = () => ROUTES_BY_ROLE[user?.role] || {};
const home = () => Object.keys(routes())[0];
let user = null;

auth.onExpired(() => {
  if (!user) return;
  user = null;
  showLogin();
  toast('Sua sessão expirou. Entre novamente.', 'error');
});

window.addEventListener('hashchange', () => route());

boot();

async function boot() {
  const restored = await auth.restore();
  if (restored) start(restored); else showLogin();
}

function showLogin() {
  document.title = 'Entrar — Argus';
  renderLogin($('#app'), { onLogin: start });
}

function start(loggedUser) {
  user = loggedUser;
  if (!routes()[location.hash]) history.replaceState(null, '', home());
  renderShell();
  route();
}

function renderShell() {
  const nav = (href, icon, text) =>
    `<a class="nav" href="${href}" data-nav="${href}"><span aria-hidden="true">${icon}</span>${text}</a>`;

  $('#app').innerHTML = `
    <aside class="sidebar">
      ${brand}
      <div class="workspace">
        <span class="avatar square">${esc(initials(ROLES[user.role]))}</span>
        <div><b>Ambiente de governança</b><span class="hint">${esc(ROLES[user.role] || user.role)}</span></div>
      </div>
      <nav aria-label="Navegação principal">
        ${user.role === 'ADMIN' ? `
        <div class="navlabel">ADMINISTRAÇÃO</div>
        ${nav('#/usuarios', '◎', 'Usuários')}` : `
        <div class="navlabel">GOVERNANÇA DE IA</div>
        ${nav('#/agentes', '▦', 'Agentes')}
        ${nav('#/modelos', '◇', 'Sites e modelos')}`}
        <div class="navlabel">CONTA</div>
        ${nav('#/configuracoes', '⚙', 'Configurações')}
      </nav>
      <div class="sidebottom">
        <div class="usercard">
          <span class="avatar">${esc(initials(user.name))}</span>
          <span class="usercard-text"><b>${esc(user.name)}</b><span class="hint">${esc(user.email)}</span></span>
        </div>
        <button class="nav" type="button" data-action="logout">↪ Sair do ambiente</button>
      </div>
    </aside>
    <main class="main">
      <header class="topbar">
        <div class="crumbs">Workspace <span class="sep">/</span><span class="current" id="page-title"></span></div>
        <div class="row">
          <span class="pill">${esc(ROLES[user.role] || user.role)}</span>
          <span class="avatar" title="${esc(user.name)}">${esc(initials(user.name))}</span>
        </div>
      </header>
      <div class="content" id="content"></div>
      <footer class="foot">
        <span>ARGUS · Governança de agentes de inteligência artificial</span>
        <span>Projeto acadêmico · Engenharia de Software</span>
      </footer>
    </main>`;

  $('[data-action="logout"]').addEventListener('click', async () => {
    const name = firstName(user.name);
    user = null;
    await auth.logout();
    // Sem tela no endereço: quem entrar depois cai na tela inicial do próprio perfil.
    history.replaceState(null, '', location.pathname);
    showLogin();
    toast(`Até logo, ${name}.`);
  });
}

async function route() {
  if (!user || !$('#content')) return;
  const view = routes()[location.hash];
  if (!view) { location.replace(home()); return; }

  document.querySelectorAll('[data-nav]').forEach((link) => {
    const active = link.dataset.nav === location.hash;
    link.classList.toggle('active', active);
    if (active) link.setAttribute('aria-current', 'page'); else link.removeAttribute('aria-current');
  });
  $('#page-title').textContent = view.title;
  document.title = `${view.title} — Argus`;

  // Contêiner novo a cada navegação: os listeners da tela anterior vão embora junto.
  const content = document.createElement('div');
  content.className = 'content';
  content.id = 'content';
  content.innerHTML = '<div class="loading">Carregando…</div>';
  $('#content').replaceWith(content);
  window.scrollTo(0, 0);

  try {
    await view.render(content, { user });
  } catch (error) {
    if (error?.code === 'SESSION_EXPIRED') return;
    content.innerHTML = `<div class="panel empty"><h2>Não foi possível carregar esta tela.</h2><p>${esc(error.message)}</p></div>`;
    showError(error);
  }
}
