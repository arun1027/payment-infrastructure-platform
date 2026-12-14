import { useState } from 'react'
import { login, register, setToken, messageFor } from './api'

export default function Login({ onLogin }: { onLogin: () => void }) {
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    setError(null); setBusy(true)
    try {
      if (mode === 'register') await register(email, password)
      const { accessToken } = await login(email, password)
      setToken(accessToken)
      onLogin()
    } catch (err) {
      setError(messageFor(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} style={{ maxWidth: 320, margin: '80px auto', display: 'grid', gap: 12 }}>
      <h1>{mode === 'login' ? 'Log in' : 'Create account'}</h1>
      <label>Email
        <input type="email" required value={email} onChange={e => setEmail(e.target.value)} />
      </label>
      <label>Password (8+ characters)
        <input type="password" required minLength={8} value={password}
               onChange={e => setPassword(e.target.value)} />
      </label>
      {error && <p role="alert" style={{ color: 'crimson' }}>{error}</p>}
      <button disabled={busy}>{busy ? 'Please wait...' : mode === 'login' ? 'Log in' : 'Register'}</button>
      <button type="button" onClick={() => setMode(mode === 'login' ? 'register' : 'login')}>
        {mode === 'login' ? 'Need an account? Register' : 'Have an account? Log in'}
      </button>
    </form>
  )
}
