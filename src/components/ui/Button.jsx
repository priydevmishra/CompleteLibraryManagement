import { LoaderCircle } from 'lucide-react'

const variants = {
  primary: 'bg-stone-900 text-white hover:bg-stone-800 disabled:bg-stone-400',
  secondary: 'border border-stone-300 bg-white text-stone-800 hover:bg-stone-50 disabled:text-stone-400',
  ghost: 'text-stone-600 hover:bg-stone-100 hover:text-stone-900 disabled:text-stone-300',
  danger: 'border border-red-200 bg-white text-red-700 hover:bg-red-50 disabled:text-red-300',
}

const sizes = {
  sm: 'h-8 px-3 text-xs gap-1.5',
  md: 'h-9 px-4 text-sm gap-2',
}

// for <Link>s that should look like buttons (a <button> inside an <a> is invalid HTML)
export function buttonStyles(variant = 'primary', size = 'md', className = '') {
  return `inline-flex shrink-0 items-center justify-center rounded-md font-medium transition-colors ${variants[variant]} ${sizes[size]} ${className}`
}

export default function Button({
  variant = 'primary',
  size = 'md',
  loading = false,
  disabled,
  className = '',
  children,
  type = 'button',
  ...props
}) {
  return (
    <button
      type={type}
      disabled={disabled || loading}
      className={buttonStyles(variant, size, `disabled:cursor-not-allowed ${className}`)}
      {...props}
    >
      {loading && <LoaderCircle className="size-4 animate-spin" />}
      {children}
    </button>
  )
}
