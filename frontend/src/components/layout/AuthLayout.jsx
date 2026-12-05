import { Library } from 'lucide-react'
import { LIBRARY_NAME } from '../../utils/config'

export default function AuthLayout({ title, subtitle, children, footer }) {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center px-4 py-12">
      <div className="w-full max-w-sm">
        <div className="mb-8 flex items-center gap-2.5">
          <span className="flex size-9 items-center justify-center rounded-md bg-stone-900 text-white">
            <Library className="size-[18px]" strokeWidth={1.75} />
          </span>
          <span className="text-sm font-semibold">{LIBRARY_NAME}</span>
        </div>
        <h1 className="text-xl font-semibold tracking-tight">{title}</h1>
        {subtitle && <p className="mt-1.5 text-sm text-stone-500">{subtitle}</p>}
        <div className="mt-6">{children}</div>
        {footer && <div className="mt-6 text-sm text-stone-500">{footer}</div>}
      </div>
    </div>
  )
}
