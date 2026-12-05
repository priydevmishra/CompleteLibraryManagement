import { LoaderCircle } from 'lucide-react'
import Button from './Button'

export function Loader({ label = 'Loading…', className = 'py-16' }) {
  return (
    <div className={`flex items-center justify-center gap-2 text-sm text-stone-500 ${className}`}>
      <LoaderCircle className="size-4 animate-spin" />
      {label}
    </div>
  )
}

export function ErrorState({ error, onRetry, className = 'py-12' }) {
  return (
    <div className={`text-center ${className}`}>
      <p className="text-sm text-stone-600">{error?.message || 'Could not load this.'}</p>
      {onRetry && (
        <Button variant="secondary" size="sm" className="mt-3" onClick={onRetry}>
          Try again
        </Button>
      )}
    </div>
  )
}

export function EmptyState({ icon: Icon, title, children, action, className = 'py-12' }) {
  return (
    <div className={`flex flex-col items-center text-center ${className}`}>
      {Icon && <Icon className="mb-3 size-6 text-stone-400" strokeWidth={1.5} />}
      <p className="text-sm font-medium text-stone-800">{title}</p>
      {children && <p className="mt-1 max-w-sm text-sm text-stone-500">{children}</p>}
      {action && <div className="mt-4">{action}</div>}
    </div>
  )
}
