import { useRef } from 'react'

export function useIdempotencyKey() {
  const ref = useRef(crypto.randomUUID())
  return { current: () => ref.current, rotate: () => { ref.current = crypto.randomUUID() } }
}
