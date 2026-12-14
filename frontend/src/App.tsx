import { useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { setToken } from './api'
import Login from './Login'
import Accounts from './Accounts'

export default function App() {
  const [authed, setAuthed] = useState(false)
  const qc = useQueryClient()
  if (!authed) return <Login onLogin={() => setAuthed(true)} />
  return <Accounts onLogout={() => { setToken(null); qc.clear(); setAuthed(false) }} />
}
