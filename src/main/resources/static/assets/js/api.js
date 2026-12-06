// Chamadas à API. O access token fica só em memória (nada em localStorage); o refresh token está num cookie
// HttpOnly. Se a API responder 401, renova o token uma vez e repete a chamada.

let accessToken = null;
let refreshing = null;
let onExpired = () => {};

export class ApiError extends Error {
  constructor(status, code, message, errors) {
    super(message);
    this.status = status;
    this.code = code;
    this.errors = errors;
  }
}

async function send(method, path, body) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`;
  try {
    return await fetch(`/api${path}`, {
      method,
      headers,
      credentials: 'same-origin',
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, 'NETWORK', 'Sem conexão com o servidor. Verifique se a aplicação está rodando.');
  }
}

async function parse(response) {
  const data = response.status === 204 ? null : await response.json().catch(() => null);
  if (!response.ok) {
    const fieldMessage = data?.errors ? Object.values(data.errors)[0] : null;
    throw new ApiError(response.status, data?.code, fieldMessage || data?.detail || 'Não foi possível concluir. Tente novamente.',
      data?.errors);
  }
  return data;
}

/** Uma única renovação por vez, mesmo com várias chamadas recebendo 401 juntas. */
function refresh() {
  if (!refreshing) {
    refreshing = fetch('/api/auth/v1/refresh', { method: 'POST', credentials: 'same-origin' })
      .then(async (response) => {
        if (!response.ok) return null;
        const data = await response.json();
        accessToken = data.accessToken;
        return data;
      })
      .catch(() => null)
      .finally(() => { refreshing = null; });
  }
  return refreshing;
}

async function request(method, path, body) {
  let response = await send(method, path, body);
  if (response.status === 401 && accessToken) {
    if (await refresh()) {
      response = await send(method, path, body);
    } else {
      accessToken = null;
      onExpired();
      throw new ApiError(401, 'SESSION_EXPIRED', 'Sua sessão expirou. Entre novamente.');
    }
  }
  return parse(response);
}

export const api = {
  get: (path) => request('GET', path),
  post: (path, body) => request('POST', path, body ?? {}),
  put: (path, body) => request('PUT', path, body),
  delete: (path) => request('DELETE', path),
};

export const auth = {
  onExpired(callback) { onExpired = callback; },

  /** Restaura a sessão pelo cookie (ao abrir ou recarregar a página). */
  async restore() {
    const data = await refresh();
    return data ? data.user : null;
  },

  /**
   * Primeira etapa: e-mail e senha. Devolve {user} (sessão aberta) ou {challenge} quando o MFA pede o código
   * enviado por e-mail ({challengeId, sentTo, expiresAt, delivery}).
   */
  async login(email, password) {
    const data = await parse(await send('POST', '/auth/v1/login', { email, password }));
    if (data.mfaRequired) return { challenge: data };
    accessToken = data.accessToken;
    return { user: data.user };
  },

  /** Segunda etapa (MFA): o código de 6 dígitos. */
  async verify(challengeId, code) {
    const data = await parse(await send('POST', '/auth/v1/login/verify', { challengeId, code }));
    accessToken = data.accessToken;
    return data.user;
  },

  async logout() {
    try {
      await send('POST', '/auth/v1/logout');
    } finally {
      accessToken = null;
    }
  },
};
