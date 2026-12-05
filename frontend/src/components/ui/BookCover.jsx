import { useState } from 'react'

// Shows the S3 cover, or a plain cloth-bound placeholder with the title.
export default function BookCover({ book, className = 'w-full aspect-[2/3]', compact = false }) {
  const [broken, setBroken] = useState(false)

  if (book?.bookCoverPhoto && !broken) {
    return (
      <img
        src={book.bookCoverPhoto}
        alt={book.title}
        loading="lazy"
        onError={() => setBroken(true)}
        className={`${className} rounded-sm border border-stone-200 bg-stone-100 object-cover`}
      />
    )
  }

  return (
    <div className={`${className} relative overflow-hidden rounded-sm border border-stone-200 bg-stone-100`}>
      <span className="absolute inset-y-0 left-0 w-1.5 bg-stone-300/70" />
      {!compact && (
        <div className="flex h-full flex-col justify-between py-3 pr-2.5 pl-4 sm:py-4 sm:pr-3 sm:pl-5">
          <span className="line-clamp-4 font-serif text-[13px] leading-snug break-words hyphens-auto text-stone-700 sm:text-[15px]">{book?.title}</span>
          <span className="h-px w-8 bg-stone-300" />
        </div>
      )}
    </div>
  )
}
