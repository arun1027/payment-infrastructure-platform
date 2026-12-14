import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createAccount, deposit, listAccounts, messageFor, transfer } from './api'
import type { Account } from './api'
import { formatMoney, parseToCents } from './money'
import { useIdempotencyKey } from './useIdempotencyKey'
import History from './History'

function DepositForm({ accounts }: { accounts: Account[] }) {
  const qc = useQueryClient()
  const key = useIdempotencyKey()
  const [id, setId] = useState(accounts[0]?.id ?? '')
  const [amount, setAmount] = useState('')
  const [msg, setMsg] = useState<string | null>(null)

  const m = useMutation({
    mutationFn: (cents: number) => deposit(id, cents, key.current()),
    onSuccess: ({ replayed }) => {
      setMsg(replayed ? 'Already processed' : 'Deposit complete')
      key.rotate(); setAmount('')
      qc.invalidateQueries({ queryKey: ['accounts'] })
      qc.invalidateQueries({ queryKey: ['entries'] })
    },
    onError: e => setMsg(messageFor(e)),
  })

  function submit(e: React.FormEvent) {
    e.preventDefault()
    const cents = parseToCents(amount)
    if (!cents) return setMsg('Enter an amount like 25.00')
    setMsg(null); m.mutate(cents)
  }

  return (
    <form onSubmit={submit} style={{ display: 'grid', gap: 8 }}>
      <h3>Deposit</h3>
      <select value={id} onChange={e => { setId(e.target.value); key.rotate() }}>
        {accounts.map(a => <option key={a.id} value={a.id}>{a.ownerName} ({a.currency})</option>)}
      </select>
      <input placeholder="Amount, e.g. 25.00" value={amount}
             onChange={e => { setAmount(e.target.value); key.rotate() }} />
      <button disabled={m.isPending}>{m.isPending ? 'Sending...' : 'Deposit'}</button>
      {msg && <p role="status">{msg}</p>}
    </form>
  )
}

function TransferForm({ accounts }: { accounts: Account[] }) {
  const qc = useQueryClient()
  const key = useIdempotencyKey()
  const [from, setFrom] = useState(accounts[0]?.id ?? '')
  const [to, setTo] = useState('')
  const [amount, setAmount] = useState('')
  const [msg, setMsg] = useState<string | null>(null)

  const m = useMutation({
    mutationFn: (cents: number) => transfer(from, to.trim(), cents, key.current()),
    onSuccess: ({ replayed }) => {
      setMsg(replayed ? 'Already processed' : 'Transfer complete')
      key.rotate(); setAmount('')
      qc.invalidateQueries({ queryKey: ['accounts'] })
      qc.invalidateQueries({ queryKey: ['entries'] })
    },
    onError: e => setMsg(messageFor(e)),
  })

  function submit(e: React.FormEvent) {
    e.preventDefault()
    const cents = parseToCents(amount)
    if (!cents) return setMsg('Enter an amount like 25.00')
    if (!to.trim()) return setMsg('Enter the destination account ID')
    setMsg(null); m.mutate(cents)
  }

  return (
    <form onSubmit={submit} style={{ display: 'grid', gap: 8 }}>
      <h3>Transfer</h3>
      <select value={from} onChange={e => { setFrom(e.target.value); key.rotate() }}>
        {accounts.map(a => <option key={a.id} value={a.id}>From: {a.ownerName} ({a.currency})</option>)}
      </select>
      <input placeholder="Destination account ID" value={to}
             onChange={e => { setTo(e.target.value); key.rotate() }} />
      <input placeholder="Amount, e.g. 25.00" value={amount}
             onChange={e => { setAmount(e.target.value); key.rotate() }} />
      <button disabled={m.isPending}>{m.isPending ? 'Sending...' : 'Send'}</button>
      {msg && <p role="status">{msg}</p>}
    </form>
  )
}

export default function Accounts({ onLogout }: { onLogout: () => void }) {
  const qc = useQueryClient()
  const accountsQuery = useQuery({ queryKey: ['accounts'], queryFn: listAccounts })
  const [name, setName] = useState('')
  const [currency, setCurrency] = useState('USD')
  const [selected, setSelected] = useState<Account | null>(null)

  const create = useMutation({
    mutationFn: () => createAccount(name, currency),
    onSuccess: () => { setName(''); qc.invalidateQueries({ queryKey: ['accounts'] }) },
  })

  const accounts = accountsQuery.data ?? []

  return (
    <div style={{ maxWidth: 720, margin: '24px auto', display: 'grid', gap: 24 }}>
      <header style={{ display: 'flex', justifyContent: 'space-between' }}>
        <h1>Accounts</h1>
        <button onClick={onLogout}>Log out</button>
      </header>

      {accountsQuery.isLoading && <p>Loading...</p>}
      {accountsQuery.isError && <p role="alert">{messageFor(accountsQuery.error)}</p>}
      {accountsQuery.isSuccess && accounts.length === 0 && <p>No accounts yet. Create one below.</p>}

      <ul style={{ display: 'grid', gap: 8, padding: 0, listStyle: 'none' }}>
        {accounts.map(a => (
          <li key={a.id} style={{ border: '1px solid #8884', borderRadius: 8, padding: 12 }}>
            <strong>{a.ownerName}</strong> - {formatMoney(a.balance, a.currency)}
            <div style={{ fontSize: 12, opacity: 0.7 }}>ID: {a.id}</div>
            <button onClick={() => setSelected(a)}>View history</button>
          </li>
        ))}
      </ul>

      {selected && <History account={selected} onClose={() => setSelected(null)} />}

      <form onSubmit={e => { e.preventDefault(); if (name.trim()) create.mutate() }}
            style={{ display: 'flex', gap: 8 }}>
        <input placeholder="Account name" value={name} onChange={e => setName(e.target.value)} />
        <input value={currency} maxLength={3} size={4}
               onChange={e => setCurrency(e.target.value.toUpperCase())} />
        <button disabled={create.isPending}>Create account</button>
      </form>

      {accounts.length > 0 && (
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 24 }}>
          <DepositForm accounts={accounts} />
          <TransferForm accounts={accounts} />
        </div>
      )}
    </div>
  )
}
