import { useEffect, useState } from 'react'

// seconds left until `seconds` from the last restart; used for "Resend code in 24s"
export function useCountdown() {
  const [left, setLeft] = useState(0)

  useEffect(() => {
    if (left <= 0) return
    const timer = setTimeout(() => setLeft((s) => s - 1), 1000)
    return () => clearTimeout(timer)
  }, [left])

  return [left, setLeft]
}
