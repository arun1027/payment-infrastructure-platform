import { useEffect, useRef } from 'react'
import { useInfiniteQuery } from '@tanstack/react-query'
import { listEntries, messageFor } from './api'
import type { Account } from './api'
import { formatMoney } from './money'

export default function History({ account, onClose }: { account: Account; onClose: () => void }) {
  const q = useInfiniteQuery({
    queryKey: ['entries', account.id],
    queryFn: ({ pageParam }) => listEntries(account.id, pageParam),
    initialPageParam: null as number | null,
    getNextPageParam: last => last.nextCursor,
  })

  const sentinel = useRef<HTMLDivElement | null>(null)
  const { hasNextPage, isFetchingNextPage, fetchNextPage } = q

  useEffect(() => {
    const el = sentinel.current
    if (!el) return
    const obs = new IntersectionObserver(entries => {
      if (entries[0].isIntersecting && hasNextPage && !isFetchingNextPage) fetchNextPage()
    })
    obs.observe(el)
    return () => obs.disconnect()
  }, [hasNextPage, isFetchingNextPage, fetchNextPage])

  const rows = q.data?.pages.flatMap(p => p.items) ?? []

  return (
    <section style={{ border: '1px solid #8884', borderRadius: 8, padding: 12 }}>
      <header style={{ display: 'flex', justifyContent: 'space-between' }}>
        <h3>History: {account.ownerName}</h3>
        <button onClick={onClose}>Close</button>
      </header>

      {q.isLoading && <p>Loading...</p>}
      {q.isError && <p role="alert">{messageFor(q.error)}</p>}
      {q.isSuccess && rows.length === 0 && <p>No activity yet.</p>}

      <ul style={{ listStyle: 'none', padding: 0, display: 'grid', gap: 4, maxHeight: 320, overflowY: 'auto' }}>
        {rows.map(e => (
          <li key={e.id} style={{ display: 'flex', justifyContent: 'space-between', gap: 12 }}>
            <span>{new Date(e.createdAt).toLocaleString()}</span>
            <span style={{ color: e.direction === 'CREDIT' ? 'seagreen' : 'crimson' }}>
              {e.direction === 'CREDIT' ? '+' : '-'}{formatMoney(e.amount, account.currency)}
            </span>
            <span style={{ opacity: 0.7 }}>Balance {formatMoney(e.balanceAfter, account.currency)}</span>
          </li>
        ))}
        <div ref={sentinel} />
      </ul>

      {q.hasNextPage && (
        <button onClick={() => q.fetchNextPage()} disabled={q.isFetchingNextPage}>
          {q.isFetchingNextPage ? 'Loading...' : 'Load more'}
        </button>
      )}
    </section>
  )
}
