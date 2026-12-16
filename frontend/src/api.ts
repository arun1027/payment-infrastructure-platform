export interface Account {
  id: string; ownerName: string; currency: string; type: string; balance: number
}

let token: string | null = null
export const setToken = (t: string | null) => { token = t }

export class ApiError extends Error {
  code: string
  status: number
  constructor(code: string, message: string, status: number) {
    super(message)
    this.code = code
    this.status = status
  }
}

const MESSAGES: Record<string, string> = {
  INSUFFICIENT_FUNDS: 'Not enough balance',
  ACCOUNT_NOT_FOUND: 'Account not found',
  CURRENCY_MISMATCH: 'Accounts use different currencies',
  VALIDATION_ERROR: 'Check the details and try again',
  IDEMPOTENCY_KEY_REUSED: 'This request changed, please resubmit',
  REQUEST_IN_PROGRESS: 'Still processing, try again in a moment',
  INVALID_CREDENTIALS: 'Invalid email or password',
  EMAIL_TAKEN: 'That email is already registered',
  UNAUTHORIZED: 'Session expired, please log in again',
  RATE_LIMITED: 'Too many attempts, wait a minute and try again',
}

export function messageFor(err: unknown): string {
  if (err instanceof ApiError) return MESSAGES[err.code] ?? err.message
  return 'Network error, please try again'
}

async function request<T>(
  path: string, method = 'GET', body?: unknown, idemKey?: string,
): Promise<{ data: T; replayed: boolean }> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' }
  if (token) headers.Authorization = `Bearer ${token}`
  if (idemKey) headers['Idempotency-Key'] = idemKey
  const res = await fetch(path, { method, headers, body: body ? JSON.stringify(body) : undefined })
  const text = await res.text()
  const json = text ? JSON.parse(text) : null
  if (!res.ok) {
    const code = res.status === 401 && !json ? 'UNAUTHORIZED' : json?.error?.code ?? 'UNKNOWN'
    throw new ApiError(code, json?.error?.message ?? res.statusText, res.status)
  }
  return { data: json as T, replayed: res.headers.get('Idempotent-Replayed') === 'true' }
}

export const register = (email: string, password: string) =>
  request('/v1/auth/register', 'POST', { email, password })

export const login = async (email: string, password: string) =>
  (await request<{ accessToken: string }>('/v1/auth/login', 'POST', { email, password })).data

export const listAccounts = async () => (await request<Account[]>('/v1/accounts')).data

export const createAccount = async (ownerName: string, currency: string) =>
  (await request<Account>('/v1/accounts', 'POST', { ownerName, currency })).data

export const deposit = (id: string, amount: number, key: string) =>
  request(`/v1/accounts/${id}/deposits`, 'POST', { amount }, key)

export const transfer = (fromAccountId: string, toAccountId: string, amount: number, key: string) =>
  request('/v1/transfers', 'POST', { fromAccountId, toAccountId, amount }, key)

export interface Entry {
  id: number; transactionId: string; accountId: string
  direction: 'DEBIT' | 'CREDIT'; amount: number; balanceAfter: number; createdAt: string
}
export interface EntryPage { items: Entry[]; nextCursor: number | null }

export const listEntries = async (accountId: string, cursor: number | null) =>
  (await request<EntryPage>(
    `/v1/accounts/${accountId}/entries?limit=20${cursor !== null ? `&cursor=${cursor}` : ''}`,
  )).data
