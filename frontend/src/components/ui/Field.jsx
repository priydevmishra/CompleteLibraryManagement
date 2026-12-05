import { useId } from 'react'

const control =
  'block w-full rounded-md border border-stone-300 bg-white px-3 text-sm text-stone-900 placeholder:text-stone-400 focus:border-stone-500 focus:outline-none focus:ring-2 focus:ring-stone-200 disabled:bg-stone-100 disabled:text-stone-500'

function Wrapper({ id, label, hint, error, children, className = '' }) {
  return (
    <div className={className}>
      {label && (
        <label htmlFor={id} className="mb-1.5 block text-sm font-medium text-stone-700">
          {label}
        </label>
      )}
      {children}
      {error ? (
        <p className="mt-1.5 text-xs text-red-600">{error}</p>
      ) : (
        hint && <p className="mt-1.5 text-xs text-stone-500">{hint}</p>
      )}
    </div>
  )
}

export function Input({ label, hint, error, className, ...props }) {
  const id = useId()
  return (
    <Wrapper id={id} label={label} hint={hint} error={error} className={className}>
      <input id={id} className={`${control} h-9`} {...props} />
    </Wrapper>
  )
}

export function Select({ label, hint, error, className, children, ...props }) {
  const id = useId()
  return (
    <Wrapper id={id} label={label} hint={hint} error={error} className={className}>
      <select id={id} className={`${control} h-9 pr-8`} {...props}>
        {children}
      </select>
    </Wrapper>
  )
}

export function Textarea({ label, hint, error, className, ...props }) {
  const id = useId()
  return (
    <Wrapper id={id} label={label} hint={hint} error={error} className={className}>
      <textarea id={id} className={`${control} py-2`} rows={4} {...props} />
    </Wrapper>
  )
}

export function FileInput({ label, hint, className, onChange, accept = 'image/*' }) {
  const id = useId()
  return (
    <Wrapper id={id} label={label} hint={hint} className={className}>
      <input
        id={id}
        type="file"
        accept={accept}
        onChange={(e) => onChange(e.target.files?.[0] ?? null)}
        className="block w-full text-sm text-stone-600 file:mr-3 file:rounded-md file:border file:border-stone-300 file:bg-white file:px-3 file:py-1.5 file:text-sm file:font-medium file:text-stone-700 hover:file:bg-stone-50"
      />
    </Wrapper>
  )
}
