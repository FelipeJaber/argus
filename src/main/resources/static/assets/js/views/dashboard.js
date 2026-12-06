import { api } from '../api.js';
import { $, DEPARTMENTS, REASONS, esc, fmtDate, head, showError } from '../ui.js';
import { empty } from './curation.js';

/**
 * Cores das decisões, iguais em todos os gráficos (a cor segue a decisão, nunca a posição). Paleta conferida com o
 * validador do guia de visualização de dados (faixa de luminosidade e separação para daltonismo); o âmbar tem pouco
 * contraste com o fundo branco, por isso todo gráfico tem legenda e a visão em tabela.
 */
const SERIES = [
  ['approved', 'Favorável', '#008a17'],
  ['approvedWithConditions', 'Favorável com condicionantes', '#f2a600'],
  ['vetoed', 'Vetado', '#ec4647'],
  ['open', 'Em revisão', '#257de0'],
];
const VETO_COLOR = '#ec4647';
const LINE_COLOR = '#24634c';
const MONTHS = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];
const MONTH_NAMES = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro',
  'outubro', 'novembro', 'dezembro'];
const STATUS = [['', 'Todos os status'], ['OPEN', 'Em revisão'], ['APPROVED', 'Favorável'],
  ['APPROVED_WITH_CONDITIONS', 'Favorável com condicionantes'], ['VETOED', 'Vetado']];
const REASON_LABEL = Object.fromEntries(REASONS.map(([code, label, nist]) => [code, [label, nist]]));

const fmt = (n, digits = 1) => (n == null ? '—' : n.toLocaleString('pt-BR', { maximumFractionDigits: digits }));
const days = (n) => (n == null ? '—' : `${fmt(n)} ${n === 1 ? 'dia' : 'dias'}`);
/** Atraso: em horas quando é menos de um dia ("7 horas" em vez de "0,3 dias"). */
const late = (n) => (n < 1 ? `${Math.max(1, Math.round(n * 24))} ${Math.round(n * 24) === 1 ? 'hora' : 'horas'}` : days(n));
const pct = (n) => (n == null ? '—' : `${fmt(n)}%`);
const total = (row) => SERIES.reduce((sum, [key]) => sum + row[key], 0);
const r1 = (n) => Math.round(n * 10) / 10;

/**
 * Painel e SLA (revisor e administrador): volume de solicitações, pareceres, tempo de resposta e prazo (SLA), com
 * filtros por ano, mês, revisor, departamento e status.
 */
export default {
  title: 'Painel e SLA',

  async render(el) {
    const filters = { year: '', month: '', reviewerId: '', department: '', status: '' };
    let data = null;

    el.innerHTML = head('ACOMPANHAMENTO', 'Painel e SLA',
      'Volume de solicitações, pareceres e prazo de resposta (SLA), por mês, revisor e departamento.') + `
      <form class="panel filters" id="filters" aria-label="Filtros do painel">
        <label>Ano<select name="year"></select></label>
        <label>Mês<select name="month"><option value="">O ano todo</option>
          ${MONTH_NAMES.map((name, i) => `<option value="${i + 1}">${name}</option>`).join('')}</select></label>
        <label>Revisor<select name="reviewerId"><option value="">Todos os revisores</option></select></label>
        <label>Departamento<select name="department"><option value="">Todos os departamentos</option>
          ${Object.entries(DEPARTMENTS).map(([code, label]) => `<option value="${code}">${esc(label)}</option>`).join('')}</select></label>
        <label>Status<select name="status">
          ${STATUS.map(([code, label]) => `<option value="${code}">${label}</option>`).join('')}</select></label>
        <button class="textbtn" type="button" id="clear">Limpar filtros</button>
      </form>
      <div id="dash"><div class="loading">Carregando…</div></div>`;

    const form = $('#filters', el);

    const load = async () => {
      const params = new URLSearchParams(Object.entries(filters).filter(([, v]) => v));
      data = await api.get(`/dashboard/v1?${params}`);
      syncFilters();
      draw();
    };

    const syncFilters = () => {
      const year = form.elements.namedItem('year');
      year.innerHTML = [...new Set([data.year, ...data.years])].sort((a, b) => b - a)
        .map((y) => `<option value="${y}">${y}</option>`).join('');
      year.value = String(data.year);
      const reviewer = form.elements.namedItem('reviewerId');
      reviewer.innerHTML = '<option value="">Todos os revisores</option>'
        + data.reviewerOptions.map((p) => `<option value="${esc(p.id)}">${esc(p.name)}</option>`).join('');
      for (const name of ['month', 'reviewerId', 'department', 'status']) form.elements.namedItem(name).value = filters[name];
    };

    const pickMonth = (month) => {
      filters.month = String(filters.month) === String(month) ? '' : String(month);
      load().catch(showError);
    };

    const draw = () => {
      const k = data.kpis;
      const period = `${data.month ? `${MONTH_NAMES[data.month - 1]} de ` : ''}${data.year}`;
      $('#dash', el).innerHTML = `
        <div class="kpis">
          ${tile('Solicitações', fmt(k.requests, 0), `em ${period} · ${k.open} em revisão`)}
          ${tile('Aprovação', pct(k.approvalRate), 'favoráveis (com ou sem condicionantes) sobre as respondidas')}
          ${tile('Tempo médio de resposta', days(k.avgResponseDays), `SLA: ${data.slaDays} dias corridos`)}
          ${tile('Respondidas no prazo', pct(k.slaCompliance), `${k.slaBreaches} fora do SLA no período`)}
          ${tile('Atrasadas agora', fmt(k.openOverdue, 0), 'abertas e com o prazo vencido',
            k.openOverdue ? '<span class="pill red">⚠ Atenção</span>' : '<span class="pill green">✓ Em dia</span>')}
        </div>
        <div class="dashgrid">
          ${chartPanel('months', `Solicitações por mês · ${data.year}`,
            'Pela data de abertura do ticket, com a decisão de cada um. Clique num mês para filtrar.', legend(SERIES),
            monthsTable(data.months), 'span2')}
          ${chartPanel('response', 'Tempo médio de resposta (dias)',
            `Da abertura do ticket ao parecer, por mês. A linha tracejada é o SLA de ${data.slaDays} dias.`, '',
            monthsTable(data.months))}
          ${chartPanel('departments', 'Solicitações por departamento', `Em ${period}.`, legend(SERIES),
            departmentsTable(data.departments))}
          <section class="panel span2">
            <div class="charthead"><div><h2>Por revisor</h2><p class="hint">Pareceres dados em ${period}.</p></div></div>
            ${reviewersTable(data.reviewers)}
          </section>
          ${chartPanel('reasons', 'Motivos de veto (NIST AI RMF)',
            'Quantas vezes cada característica foi citada nos vetos. Um veto pode citar mais de uma.', '',
            reasonsTable(data.reasons), 'span2')}
          <section class="panel span2">
            <div class="charthead"><div><h2>Fora do prazo</h2>
              <p class="hint">Tickets ainda abertos depois do prazo e respostas dadas com atraso.</p></div></div>
            ${alertsTable(data.slaAlerts)}
          </section>
        </div>`;
      drawCharts();
    };

    const drawCharts = () => {
      if (!data) return;
      monthsChart($('#c-months', el), data.months, data.month, pickMonth);
      responseChart($('#c-response', el), data.months, data.slaDays, data.month, pickMonth);
      departmentsChart($('#c-departments', el), data.departments);
      reasonsChart($('#c-reasons', el), data.reasons);
    };

    form.addEventListener('change', (event) => {
      const { name, value } = event.target;
      filters[name] = value;
      load().catch(showError);
    });
    $('#clear', el).addEventListener('click', () => {
      Object.assign(filters, { month: '', reviewerId: '', department: '', status: '' });
      load().catch(showError);
    });
    el.addEventListener('click', (event) => {
      const toggle = event.target.closest('[data-toggle-table]');
      if (!toggle) return;
      const id = toggle.dataset.toggleTable;
      const chart = $(`#c-${id}`, el).closest('.chartbody');
      const table = $(`#t-${id}`, el);
      const showTable = table.hidden;
      table.hidden = !showTable;
      chart.hidden = showTable;
      toggle.textContent = showTable ? 'Ver como gráfico' : 'Ver como tabela';
      toggle.setAttribute('aria-pressed', String(showTable));
      if (!showTable) drawCharts();
    });

    // Os gráficos são desenhados na largura disponível; redesenha quando ela muda.
    let lastWidth = 0;
    new ResizeObserver(([entry]) => {
      const width = Math.round(entry.contentRect.width);
      if (width && width !== lastWidth) { lastWidth = width; drawCharts(); }
    }).observe($('#dash', el));

    await load();
  },
};

// --- peças do painel ---

function tile(label, value, note, badge = '') {
  return `<div class="kpi"><span class="kpi-label">${label}</span>
    <div class="kpi-main"><span class="kpi-value">${value}</span>${badge}</div><div class="hint">${note}</div></div>`;
}

// A CSP da página não aceita style="..." no HTML: as amostras de cor usam classes (s-approved etc.).
const legend = (series) => `<ul class="legend">${series.map(([key, label]) =>
  `<li><span class="swatch s-${key}"></span>${label}</li>`).join('')}</ul>`;

function chartPanel(id, title, note, top, table, span = '') {
  return `<section class="panel ${span}">
    <div class="charthead"><div><h2>${title}</h2><p class="hint">${note}</p></div>
      <button class="textbtn" type="button" data-toggle-table="${id}" aria-pressed="false">Ver como tabela</button></div>
    <div class="chartbody">${top}<div class="chart" id="c-${id}"></div></div>
    <div class="charttable" id="t-${id}" hidden>${table}</div>
  </section>`;
}

// --- tabelas (também são a visão acessível de cada gráfico) ---

function monthsTable(months) {
  return `<div class="tablewrap"><table class="numbers">
    <thead><tr><th>Mês</th><th>Solicitações</th>${SERIES.map(([, label]) => `<th>${label}</th>`).join('')}
      <th>Tempo médio</th><th>Fora do SLA</th></tr></thead>
    <tbody>${months.map((r) => `<tr><td>${MONTH_NAMES[r.month - 1]}</td><td>${r.requests}</td>
      ${SERIES.map(([key]) => `<td>${r[key]}</td>`).join('')}
      <td>${days(r.avgResponseDays)}</td><td>${r.slaBreaches}</td></tr>`).join('')}</tbody></table></div>`;
}

function departmentsTable(rows) {
  if (!rows.length) return empty('Nenhuma solicitação no período.');
  return `<div class="tablewrap"><table class="numbers">
    <thead><tr><th>Departamento</th><th>Solicitações</th>${SERIES.map(([, label]) => `<th>${label}</th>`).join('')}</tr></thead>
    <tbody>${rows.map((r) => `<tr><td>${esc(DEPARTMENTS[r.department] || r.department)}</td><td>${r.requests}</td>
      ${SERIES.map(([key]) => `<td>${r[key]}</td>`).join('')}</tr>`).join('')}</tbody></table></div>`;
}

function reasonsTable(rows) {
  if (!rows.length) return empty('Nenhum veto no período.');
  return `<div class="tablewrap"><table class="numbers">
    <thead><tr><th>Motivo</th><th>Característica no NIST AI RMF</th><th>Vetos</th></tr></thead>
    <tbody>${rows.map((r) => `<tr><td>${esc(REASON_LABEL[r.reason]?.[0] || r.reason)}</td>
      <td>${esc(REASON_LABEL[r.reason]?.[1] || '—')}</td><td>${r.count}</td></tr>`).join('')}</tbody></table></div>`;
}

function reviewersTable(rows) {
  if (!rows.length) return empty('Nenhum parecer no período.');
  return `<div class="tablewrap"><table class="numbers">
    <thead><tr><th>Revisor</th><th>Pareceres</th><th>Favorável</th><th>Com condicionantes</th><th>Vetado</th>
      <th>Decisões</th><th>Tempo médio</th><th>Fora do SLA</th></tr></thead>
    <tbody>${rows.map((r) => `<tr>
      <td><strong>${esc(r.name)}</strong></td><td>${r.answered}</td><td>${r.approved}</td>
      <td>${r.approvedWithConditions}</td><td>${r.vetoed}</td>
      <td>${splitBar(r)}</td>
      <td>${days(r.avgResponseDays)}</td>
      <td>${r.slaBreaches ? `<span class="pill red">${r.slaBreaches} fora do prazo</span>` : '<span class="pill green">✓ Nenhum</span>'}</td>
    </tr>`).join('')}</tbody></table></div>`;
}

/** Barrinha com a proporção das decisões de um revisor (os números estão nas colunas ao lado). */
function splitBar(r) {
  const parts = SERIES.slice(0, 3).filter(([key]) => r[key] > 0);
  const sum = parts.reduce((s, [key]) => s + r[key], 0);
  if (!sum) return '<span class="muted">—</span>';
  const width = 120 - 2 * (parts.length - 1);
  let x = 0;
  return `<svg class="splitbar" width="120" height="10" aria-hidden="true">${parts.map(([key, , color]) => {
    const w = Math.max(2, (r[key] / sum) * width);
    const rect = `<rect x="${r1(x)}" y="0" width="${r1(w)}" height="10" rx="2" fill="${color}"/>`;
    x += w + 2;
    return rect;
  }).join('')}</svg>`;
}

function alertsTable(rows) {
  if (!rows.length) return empty('Nenhum ticket fora do prazo no período.');
  return `<div class="tablewrap"><table>
    <thead><tr><th>Ticket</th><th>Agente</th><th>Solicitado por</th><th>Revisor</th><th>Aberto em</th><th>Prazo</th>
      <th>Situação</th></tr></thead>
    <tbody>${rows.map((a) => `<tr>
      <td><b>#${a.ticketId}</b></td>
      <td><strong>${esc(a.agent)}</strong></td>
      <td>${esc(a.owner)}</td>
      <td>${a.reviewer ? esc(a.reviewer) : '<span class="muted">Aguardando</span>'}</td>
      <td>${esc(fmtDate(a.openedAt))}</td>
      <td>${esc(fmtDate(a.dueAt))}</td>
      <td>${a.open
        ? `<span class="pill red">Aberto · ${late(a.daysLate)} de atraso</span>`
        : `<span class="pill amber">Respondido ${late(a.daysLate)} depois do prazo</span>`}</td>
    </tr>`).join('')}</tbody></table></div>`;
}

// --- gráficos (SVG desenhado na largura do contêiner) ---

/** Escala com 4 ou 5 divisões "redondas" de 0 até um pouco acima do máximo. */
function scale(max) {
  const target = Math.max(max, 4);
  const raw = target / 4;
  const mag = 10 ** Math.floor(Math.log10(raw));
  const step = Math.max(1, [1, 2, 5, 10].map((f) => f * mag).find((s) => s >= raw));
  const top = Math.ceil(target / step) * step;
  const values = [];
  for (let v = 0; v <= top; v += step) values.push(v);
  return { top, values };
}

/** Barra com a ponta de dados arredondada (4px) e a base reta, apoiada no eixo. */
const roundTop = (x, y, w, h, r = 4) => {
  const k = Math.min(r, h, w / 2);
  return `M${r1(x)},${r1(y + h)}V${r1(y + k)}Q${r1(x)},${r1(y)} ${r1(x + k)},${r1(y)}H${r1(x + w - k)}`
    + `Q${r1(x + w)},${r1(y)} ${r1(x + w)},${r1(y + k)}V${r1(y + h)}Z`;
};
const roundRight = (x, y, w, h, r = 4) => {
  const k = Math.min(r, w, h / 2);
  return `M${r1(x)},${r1(y)}H${r1(x + w - k)}Q${r1(x + w)},${r1(y)} ${r1(x + w)},${r1(y + k)}V${r1(y + h - k)}`
    + `Q${r1(x + w)},${r1(y + h)} ${r1(x + w - k)},${r1(y + h)}H${r1(x)}Z`;
};

/**
 * Tooltip e foco: cada marca tem uma área de toque maior que ela ({@code .hit}, com data-i). Passar o mouse ou
 * focar pelo teclado mostra o tooltip; clicar ou Enter chama onPick.
 */
function interactive(box, { content, anchor, onHover, onPick }) {
  const tip = box.querySelector('.tip');
  const hitOf = (event) => event.target.closest?.('.hit');
  const show = (hit) => {
    const i = Number(hit.dataset.i);
    tip.innerHTML = content(i);
    tip.hidden = false;
    const [x, y] = anchor(i);
    const half = tip.offsetWidth / 2;
    tip.style.left = `${Math.min(Math.max(x, half + 2), box.clientWidth - half - 2)}px`;
    tip.style.top = `${y}px`;
    onHover?.(i);
  };
  const hide = () => { tip.hidden = true; onHover?.(null); };
  box.onpointerover = (event) => { const hit = hitOf(event); if (hit) show(hit); };
  box.onpointerleave = hide;
  box.onfocusin = (event) => { const hit = hitOf(event); if (hit) show(hit); };
  box.onfocusout = hide;
  if (!onPick) return;
  box.onclick = (event) => { const hit = hitOf(event); if (hit) onPick(Number(hit.dataset.i)); };
  box.onkeydown = (event) => {
    const hit = hitOf(event);
    if (hit && (event.key === 'Enter' || event.key === ' ')) { event.preventDefault(); onPick(Number(hit.dataset.i)); }
  };
}

const tipRows = (rows) => rows.map(([label, value, key]) => `<div class="tiprow">${key
  ? `<span class="swatch s-${key}"></span>` : ''}<span>${label}</span><b>${value}</b></div>`).join('');

/** Barras empilhadas por mês: uma cor por decisão, 2px de respiro entre os segmentos. */
function monthsChart(box, months, selected, onPick) {
  const W = box?.clientWidth;
  if (!W) return;
  const H = 250;
  const m = { t: 12, r: 6, b: 28, l: 34 };
  const pw = W - m.l - m.r;
  const ph = H - m.t - m.b;
  const { top, values } = scale(Math.max(...months.map(total)));
  const y = (v) => m.t + ph - (v / top) * ph;
  const band = pw / 12;
  const bw = Math.min(24, band * 0.56);
  const cx = (i) => m.l + band * i + band / 2;

  let bands = '';
  let bars = '';
  let hits = '';
  months.forEach((row, i) => {
    bands += `<rect class="band ${selected === i + 1 ? 'sel' : ''}" data-band="${i}" x="${r1(m.l + band * i)}" y="${m.t}"
      width="${r1(band)}" height="${ph}" rx="6"/>`;
    const parts = SERIES.filter(([key]) => row[key] > 0);
    let acc = 0;
    parts.forEach(([key, , color], j) => {
      const y0 = y(acc);
      acc += row[key];
      const y1 = y(acc);
      const x = cx(i) - bw / 2;
      if (j === parts.length - 1) {
        bars += `<path d="${roundTop(x, y1, bw, y0 - y1)}" fill="${color}"/>`;
      } else {
        const h = Math.max(1, y0 - y1 - 2);
        bars += `<rect x="${r1(x)}" y="${r1(y0 - h)}" width="${r1(bw)}" height="${r1(h)}" fill="${color}"/>`;
      }
    });
    hits += `<rect class="hit" data-i="${i}" x="${r1(m.l + band * i)}" y="${m.t}" width="${r1(band)}" height="${ph + m.b}"
      tabindex="0" role="button" aria-label="${MONTH_NAMES[i]}: ${total(row)} solicitações. Filtrar por este mês."/>`;
  });

  box.innerHTML = `<svg width="${W}" height="${H}" role="img" aria-label="Solicitações por mês, empilhadas por decisão">
      ${bands}
      ${values.map((v) => `<line class="grid" x1="${m.l}" x2="${W - m.r}" y1="${r1(y(v))}" y2="${r1(y(v))}"/>
        <text class="tick" x="${m.l - 8}" y="${r1(y(v) + 4)}" text-anchor="end">${v}</text>`).join('')}
      ${bars}
      ${months.map((row, i) => `<text class="tick ${selected === i + 1 ? 'sel' : ''}" x="${r1(cx(i))}" y="${H - 9}"
        text-anchor="middle">${MONTHS[i]}</text>`).join('')}
      ${hits}
    </svg><div class="tip" hidden></div>`;

  interactive(box, {
    content: (i) => {
      const row = months[i];
      return `<div class="tiptitle">${MONTH_NAMES[i]} · ${row.requests} solicitações</div>
        ${tipRows(SERIES.map(([key, label]) => [label, row[key], key]))}
        ${tipRows([['Fora do SLA', row.slaBreaches]])}`;
    },
    anchor: (i) => [cx(i), y(total(months[i])) - 10],
    onHover: (i) => box.querySelectorAll('[data-band]').forEach((b) => b.classList.toggle('on', Number(b.dataset.band) === i)),
    onPick: (i) => onPick(i + 1),
  });
}

/** Linha do tempo médio de resposta por mês, com a referência do SLA tracejada. */
function responseChart(box, months, slaDays, selected, onPick) {
  const W = box?.clientWidth;
  if (!W) return;
  const H = 230;
  const m = { t: 14, r: 12, b: 28, l: 34 };
  const pw = W - m.l - m.r;
  const ph = H - m.t - m.b;
  const valuesByMonth = months.map((r) => r.avgResponseDays);
  const { top, values } = scale(Math.max(slaDays * 1.4, ...valuesByMonth.filter((v) => v != null)));
  const y = (v) => m.t + ph - (v / top) * ph;
  const band = pw / 12;
  const cx = (i) => m.l + band * i + band / 2;

  // A linha quebra nos meses sem resposta.
  let path = '';
  let pen = false;
  valuesByMonth.forEach((v, i) => {
    if (v == null) { pen = false; return; }
    path += `${pen ? 'L' : 'M'}${r1(cx(i))},${r1(y(v))}`;
    pen = true;
  });
  const last = valuesByMonth.reduce((found, v, i) => (v == null ? found : i), -1);

  box.innerHTML = `<svg width="${W}" height="${H}" role="img" aria-label="Tempo médio de resposta por mês, em dias">
      ${months.map((r, i) => `<rect class="band ${selected === i + 1 ? 'sel' : ''}" data-band="${i}" x="${r1(m.l + band * i)}"
        y="${m.t}" width="${r1(band)}" height="${ph}" rx="6"/>`).join('')}
      ${values.map((v) => `<line class="grid" x1="${m.l}" x2="${W - m.r}" y1="${r1(y(v))}" y2="${r1(y(v))}"/>
        <text class="tick" x="${m.l - 8}" y="${r1(y(v) + 4)}" text-anchor="end">${v}</text>`).join('')}
      <line class="sla" x1="${m.l}" x2="${W - m.r}" y1="${r1(y(slaDays))}" y2="${r1(y(slaDays))}"/>
      <text class="tick strong" x="${W - m.r}" y="${r1(y(slaDays) - 6)}" text-anchor="end">SLA ${slaDays} dias</text>
      <line class="cross" x1="0" x2="0" y1="${m.t}" y2="${m.t + ph}" visibility="hidden"/>
      <path d="${path}" fill="none" stroke="${LINE_COLOR}" stroke-width="2" stroke-linejoin="round" stroke-linecap="round"/>
      ${valuesByMonth.map((v, i) => (v == null ? '' : `<circle cx="${r1(cx(i))}" cy="${r1(y(v))}" r="4"
        fill="${LINE_COLOR}" stroke="#fff" stroke-width="2"/>`)).join('')}
      ${last >= 0 ? `<text class="value" x="${r1(cx(last))}" y="${r1(y(valuesByMonth[last]) - 12)}"
        text-anchor="middle">${fmt(valuesByMonth[last])}</text>` : ''}
      ${months.map((r, i) => `<text class="tick ${selected === i + 1 ? 'sel' : ''}" x="${r1(cx(i))}" y="${H - 9}"
        text-anchor="middle">${MONTHS[i]}</text>`).join('')}
      ${months.map((r, i) => `<rect class="hit" data-i="${i}" x="${r1(m.l + band * i)}" y="${m.t}" width="${r1(band)}"
        height="${ph + m.b}" tabindex="0" role="button"
        aria-label="${MONTH_NAMES[i]}: ${days(r.avgResponseDays)} em média. Filtrar por este mês."/>`).join('')}
    </svg><div class="tip" hidden></div>`;

  const cross = box.querySelector('.cross');
  interactive(box, {
    content: (i) => {
      const r = months[i];
      const above = r.avgResponseDays != null && r.avgResponseDays > slaDays;
      return `<div class="tiptitle">${MONTH_NAMES[i]}</div>
        ${tipRows([['Tempo médio', days(r.avgResponseDays)], ['Respondidas', r.approved + r.approvedWithConditions + r.vetoed],
          ['Fora do SLA', r.slaBreaches]])}
        ${above ? '<div class="tipnote">Média acima do SLA</div>' : ''}`;
    },
    anchor: (i) => [cx(i), y(valuesByMonth[i] ?? 0) - 12],
    onHover: (i) => {
      box.querySelectorAll('[data-band]').forEach((b) => b.classList.toggle('on', Number(b.dataset.band) === i));
      cross.setAttribute('visibility', i == null ? 'hidden' : 'visible');
      if (i != null) { cross.setAttribute('x1', r1(cx(i))); cross.setAttribute('x2', r1(cx(i))); }
    },
    onPick: (i) => onPick(i + 1),
  });
}

/** Barras horizontais empilhadas por departamento, com o total no fim de cada barra. */
function departmentsChart(box, rows) {
  const W = box?.clientWidth;
  if (!W) return;
  if (!rows.length) { box.innerHTML = empty('Nenhuma solicitação no período.'); return; }
  const rowH = 30;
  const barH = 16;
  const labelW = Math.min(170, W * 0.38);
  const valueW = 34;
  const H = rows.length * rowH + 4;
  const pw = W - labelW - valueW;
  const { top } = scale(Math.max(...rows.map((r) => r.requests)));
  const x = (v) => labelW + (v / top) * pw;

  box.innerHTML = `<svg width="${W}" height="${H}" role="img" aria-label="Solicitações por departamento, empilhadas por decisão">
      ${rows.map((r, i) => {
        const yTop = i * rowH + (rowH - barH) / 2;
        const parts = SERIES.filter(([key]) => r[key] > 0);
        let acc = 0;
        const segments = parts.map(([key, , color], j) => {
          const x0 = x(acc);
          acc += r[key];
          const x1 = x(acc);
          if (j === parts.length - 1) return `<path d="${roundRight(x0, yTop, x1 - x0, barH)}" fill="${color}"/>`;
          return `<rect x="${r1(x0)}" y="${r1(yTop)}" width="${r1(Math.max(1, x1 - x0 - 2))}" height="${barH}" fill="${color}"/>`;
        }).join('');
        return `<rect class="band" data-band="${i}" x="0" y="${i * rowH}" width="${W}" height="${rowH}" rx="6"/>
          <text class="tick label" x="${r1(labelW - 10)}" y="${r1(i * rowH + rowH / 2 + 4)}" text-anchor="end">${esc(DEPARTMENTS[r.department] || r.department)}</text>
          ${segments}
          <text class="value" x="${r1(x(r.requests) + 6)}" y="${r1(i * rowH + rowH / 2 + 4)}">${r.requests}</text>
          <rect class="hit" data-i="${i}" x="0" y="${i * rowH}" width="${W}" height="${rowH}" tabindex="0"
            aria-label="${esc(DEPARTMENTS[r.department])}: ${r.requests} solicitações"/>`;
      }).join('')}
    </svg><div class="tip" hidden></div>`;

  interactive(box, {
    content: (i) => {
      const r = rows[i];
      return `<div class="tiptitle">${esc(DEPARTMENTS[r.department])} · ${r.requests} solicitações</div>
        ${tipRows(SERIES.map(([key, label]) => [label, r[key], key]))}`;
    },
    anchor: (i) => [x(rows[i].requests / 2), i * rowH + 2],
    onHover: (i) => box.querySelectorAll('[data-band]').forEach((b) => b.classList.toggle('on', Number(b.dataset.band) === i)),
  });
}

/** Barras horizontais com quantas vezes cada motivo do NIST AI RMF foi citado nos vetos. */
function reasonsChart(box, rows) {
  const W = box?.clientWidth;
  if (!W) return;
  if (!rows.length) { box.innerHTML = empty('Nenhum veto no período.'); return; }
  const rowH = 30;
  const barH = 16;
  const labelW = Math.min(225, W * 0.45);
  const valueW = 30;
  const H = rows.length * rowH + 4;
  const { top } = scale(Math.max(...rows.map((r) => r.count)));
  const x = (v) => labelW + (v / top) * (W - labelW - valueW);

  box.innerHTML = `<svg width="${W}" height="${H}" role="img" aria-label="Motivos de veto">
      ${rows.map((r, i) => {
        const yTop = i * rowH + (rowH - barH) / 2;
        const [label] = REASON_LABEL[r.reason] || [r.reason];
        return `<rect class="band" data-band="${i}" x="0" y="${i * rowH}" width="${W}" height="${rowH}" rx="6"/>
          <text class="tick label" x="${r1(labelW - 10)}" y="${r1(i * rowH + rowH / 2 + 4)}" text-anchor="end">${esc(label)}</text>
          <path d="${roundRight(labelW, yTop, x(r.count) - labelW, barH)}" fill="${VETO_COLOR}"/>
          <text class="value" x="${r1(x(r.count) + 6)}" y="${r1(i * rowH + rowH / 2 + 4)}">${r.count}</text>
          <rect class="hit" data-i="${i}" x="0" y="${i * rowH}" width="${W}" height="${rowH}" tabindex="0"
            aria-label="${esc(label)}: ${r.count} vetos"/>`;
      }).join('')}
    </svg><div class="tip" hidden></div>`;

  interactive(box, {
    content: (i) => {
      const [label, nist] = REASON_LABEL[rows[i].reason] || [rows[i].reason];
      return `<div class="tiptitle">${esc(label)}</div>
        ${tipRows([['Citado em', `${rows[i].count} ${rows[i].count === 1 ? 'veto' : 'vetos'}`]])}
        ${nist ? `<div class="tipnote">NIST AI RMF: ${esc(nist)}</div>` : ''}`;
    },
    anchor: (i) => [x(rows[i].count / 2), i * rowH + 2],
    onHover: (i) => box.querySelectorAll('[data-band]').forEach((b) => b.classList.toggle('on', Number(b.dataset.band) === i)),
  });
}
