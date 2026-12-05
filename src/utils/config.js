export const LIBRARY_NAME = import.meta.env.VITE_LIBRARY_NAME || 'City Library'

// Same as library.late.finePerDay on the backend. Only used to show the fine that is still growing on overdue books.
export const FINE_PER_DAY = 5

// Same as issueRecord.book.returnedDays on the backend: a book is due back this many days after it is issued.
export const LOAN_DAYS = 14
