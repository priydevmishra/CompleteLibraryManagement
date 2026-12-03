import { useState } from 'react'
import { initials } from '../../utils/format'

export default function Avatar({ name, src, size = 'size-9', text = 'text-xs' }) {
  const [broken, setBroken] = useState(false)
  if (src && !broken) {
    return <img src={src} alt="" onError={() => setBroken(true)} className={`${size} shrink-0 rounded-full object-cover`} />
  }
  return (
    <span className={`${size} ${text} inline-flex shrink-0 items-center justify-center rounded-full bg-stone-200 font-medium text-stone-700`}>
      {initials(name)}
    </span>
  )
}
