import { api } from '../api.js';
import { $, esc, head, openDialog, showError, toast } from '../ui.js';

/** Sites e modelos de IA: todos consultam; o revisor cadastra e remove. */
export default {
  title: 'Sites e modelos',

  async render(el, { user }) {
    const reviewer = user.role === 'REVIEWER';

    el.innerHTML = head('CATÁLOGO', 'Sites e modelos',
      'Modelos de IA que podem ser usados nos agentes, com o site onde cada um é usado.') + `
      ${reviewer ? `
        <form class="panel" id="modelform" novalidate>
          <h2>Novo modelo</h2>
          <div class="fields three">
            <div><label for="m-site">Site / provedor *</label>
              <input id="m-site" name="site" required maxlength="80" placeholder="Ex.: OpenAI"></div>
            <div><label for="m-name">Modelo *</label>
              <input id="m-name" name="name" required maxlength="120" placeholder="Ex.: GPT-5"></div>
            <div><label for="m-url">Endereço do site</label>
              <input id="m-url" name="url" type="url" maxlength="255" placeholder="https://chatgpt.com"></div>
          </div>
          <div class="form-error" role="alert"></div>
          <button class="btn" type="submit">+ Adicionar modelo</button>
        </form>` : '<div class="notice">Somente revisores cadastram sites e modelos. Escolha um destes ao enviar um agente.</div>'}
      <div class="panel">
        <h2>Modelos cadastrados</h2>
        <div id="list"></div>
      </div>`;

    const load = async () => {
      const models = await api.get('/models/v1');
      $('#list', el).innerHTML = models.length ? `<div class="tablewrap"><table>
          <thead><tr><th>Site</th><th>Modelo</th><th>Endereço</th>${reviewer ? '<th>Ação</th>' : ''}</tr></thead>
          <tbody>${models.map((m) => `<tr>
            <td><strong>${esc(m.site)}</strong></td>
            <td>${esc(m.name)}</td>
            <td>${m.url ? `<a class="link" href="${esc(m.url)}" target="_blank" rel="noopener noreferrer">${esc(m.url)} ↗</a>` : '<span class="muted">—</span>'}</td>
            ${reviewer ? `<td class="actions"><button class="textbtn danger" type="button" data-remove="${esc(m.id)}"
              data-name="${esc(`${m.name} · ${m.site}`)}">Remover</button></td>` : ''}
          </tr>`).join('')}</tbody></table></div>`
        : '<div class="empty">Nenhum modelo cadastrado.</div>';
    };

    if (reviewer) {
      const form = $('#modelform', el);
      form.addEventListener('submit', async (event) => {
        event.preventDefault();
        const error = $('.form-error', form);
        error.textContent = '';
        if (!form.reportValidity()) return;
        const value = (name) => form.elements.namedItem(name).value.trim();
        const button = event.submitter;
        button.disabled = true;
        try {
          const model = await api.post('/models/v1', { site: value('site'), name: value('name'), url: value('url') || null });
          form.reset();
          toast(`${model.name} (${model.site}) cadastrado.`);
          await load();
        } catch (err) {
          error.textContent = err.message;
        } finally {
          button.disabled = false;
        }
      });

      el.addEventListener('click', async (event) => {
        const button = event.target.closest('[data-remove]');
        if (!button) return;
        const removed = await openDialog({
          title: 'Remover modelo?',
          body: `<p>${esc(button.dataset.name)} deixa de aparecer para novos agentes. Modelos usados por algum agente não podem ser removidos.</p>`,
          actions: [{ label: 'Remover', value: 'remove', kind: 'danger', run: () => api.delete(`/models/v1/${button.dataset.remove}`) }],
        });
        if (removed) {
          toast('Modelo removido.');
          await load().catch(showError);
        }
      });
    }

    await load();
  },
};
