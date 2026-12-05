import { Check, Minus } from 'lucide-react'
import { passwordRules } from '../utils/password'

export default function PasswordChecklist({ password }) {
  return (
    <ul className="space-y-1 text-xs">
      {passwordRules.map((rule) => {
        const ok = rule.test(password)
        return (
          <li key={rule.label} className={`flex items-center gap-2 ${ok ? 'text-stone-800' : 'text-stone-400'}`}>
            {ok ? <Check className="size-3.5" /> : <Minus className="size-3.5" />}
            {rule.label}
          </li>
        )
      })}
    </ul>
  )
}
