import { api } from '../api.js';
import { esc, fmtDate, head, openDialog, showError, toast } from '../ui.js';
import { empty } from './curation.js';

/**
 * Modelos homologados: os modelos de IA aprovados pela empresa, os únicos que podem ser escolhidos na solicitação
 * de um agente. Novos modelos não são pedidos aqui: passam pelo fluxo corporativo (Arquitetura, Segurança e
 * Jurídico, POC e orçamento) e, aprovados, são registrados pelo revisor da governança.
 */
export default {
  title: 'Modelos homologados',

  async render(el, { user }) {
    const reviewer = user.role === 'REVIEWER';
    el.innerHTML = head('CATÁLOGO', 'Modelos homologados',
      'Os modelos de IA aprovados pela empresa. Só eles podem ser escolhidos na solicitação de um agente.',
      reviewer ? '<button class="btn" type="button" data-action="new">+ Registrar modelo homologado</button>' : '') + `
      <div class="panel" id="list"><div class="loading">Carregando…</div></div>
      <section class="panel flow">
        <h2>Precisa de um modelo que não está na lista?</h2>
        <p class="muted">Novos modelos não são pedidos no Argus: eles seguem o fluxo corporativo de contratação de
          tecnologia. Quando tudo estiver aprovado, a governança registra o modelo aqui.</p>
        <ol class="steps">
          <li><b>Demanda para a Arquitetura de TI</b><span>Descreva o caso de uso e por que os modelos homologados não atendem.</span></li>
          <li><b>Segurança da Informação e Jurídico</b><span>Avaliam riscos, contrato, retenção de dados e LGPD.</span></li>
          <li><b>POC e orçamento</b><span>A área testa o modelo numa prova de conceito e aprova o custo.</span></li>
          <li><b>Homologação registrada</b><span>A governança registra o modelo com a referência da aprovação e ele passa a aparecer na solicitação de agentes.</span></li>
        </ol>
      </section>`;

    let models = [];
    const load = async () => {
      models = await api.get('/models/v1');
      el.querySelector('#list').innerHTML = modelsTable(models, reviewer);
    };

    el.addEventListener('click', async (event) => {
      const button = event.target.closest('[data-action]');
      if (!button) return;
      const { action, id } = button.dataset;
      try {
        if (action === 'new' && await registerForm()) {
          toast('Modelo registrado: já pode ser escolhido nas solicitações de agentes.');
          await load();
        }
        if (action === 'remove') {
          const model = models.find((m) => m.id === id);
          const removed = await openDialog({
            title: 'Retirar modelo homologado?',
            body: `<p><b>${esc(model.name)}</b> · ${esc(model.site)} deixa de aparecer na solicitação de agentes. A
              retirada fica registrada na trilha de auditoria.</p>
              <p class="hint">Modelos usados por algum agente não podem ser retirados.</p>`,
            actions: [{ label: 'Retirar', value: 'remove', kind: 'danger', run: () => api.delete(`/models/v1/${model.id}`) }],
          });
          if (removed) {
            toast('Modelo retirado da lista de homologados.');
            await load();
          }
        }
      } catch (error) {
        showError(error);
      }
    });

    await load();
  },
};

const link = (url) => (url
  ? `<a class="link" href="${esc(url)}" target="_blank" rel="noopener noreferrer">${esc(url.replace(/^https?:\/\//, ''))} ↗</a>`
  : '<span class="muted">—</span>');

function modelsTable(models, reviewer) {
  if (!models.length) return empty('Nenhum modelo homologado ainda.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Modelo</th><th>Uso homologado</th><th>Homologação</th><th>Agentes</th>
      ${reviewer ? '<th>Ação</th>' : ''}</tr></thead>
    <tbody>${models.map((m) => `<tr>
      <td><strong>${esc(m.name)}</strong><br><span class="muted">${esc(m.site)}</span><br>${link(m.url)}</td>
      <td class="wraptext">${esc(m.description)}</td>
      <td>${m.reference ? `<b>${esc(m.reference)}</b><br>` : ''}<span class="muted">Registrado por
        ${esc(m.registeredBy?.name)}<br>em ${esc(fmtDate(m.createdAt))}</span></td>
      <td>${m.agents ? `<span class="pill neutral">${m.agents} ${m.agents === 1 ? 'agente' : 'agentes'}</span>` : '<span class="muted">Nenhum</span>'}</td>
      ${reviewer ? `<td class="actions">${m.agents
        ? '<span class="muted" title="Modelos usados por algum agente não podem ser retirados.">Em uso</span>'
        : `<button class="textbtn danger" type="button" data-action="remove" data-id="${esc(m.id)}">Retirar</button>`}</td>` : ''}
    </tr>`).join('')}</tbody></table></div>`;
}

function registerForm() {
  return openDialog({
    title: 'Registrar modelo homologado',
    wide: true,
    body: `
      <div class="notice">Registre só modelos aprovados no fluxo corporativo (Arquitetura, Segurança e Jurídico, POC e
        orçamento). O registro fica na trilha de auditoria com o seu nome.</div>
      <div class="fields">
        <div><label for="m-site">Provedor *</label>
          <input id="m-site" name="site" required maxlength="80" placeholder="Ex.: OpenAI"></div>
        <div><label for="m-name">Modelo *</label>
          <input id="m-name" name="name" required maxlength="120" placeholder="Ex.: GPT-5"></div>
        <div><label for="m-url">Endereço</label>
          <input id="m-url" name="url" type="url" maxlength="255" placeholder="https://openai.com"></div>
        <div><label for="m-ref">Referência da homologação</label>
          <input id="m-ref" name="reference" maxlength="120" placeholder="Ex.: ARQ-2026-014"></div>
        <div class="full"><label for="m-desc">Uso homologado *</label>
          <textarea id="m-desc" name="description" required maxlength="500" rows="3"
            placeholder="Para que o modelo pode ser usado e com que tipo de dado."></textarea></div>
      </div>`,
    actions: [{
      label: 'Registrar modelo',
      value: 'register',
      run: (form) => {
        const value = (name) => form.elements.namedItem(name).value.trim();
        return api.post('/models/v1', {
          site: value('site'), name: value('name'), url: value('url') || null,
          description: value('description'), reference: value('reference') || null,
        });
      },
    }],
  });
}
