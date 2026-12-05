// Mirrors the backend PasswordPolicy so users see what's missing before submitting.
// The server still has the final say (it also rejects common words and the email name).
export const passwordRules = [
  { label: '8 to 64 characters', test: (p) => p.length >= 8 && p.length <= 64 },
  { label: 'An uppercase and a lowercase letter', test: (p) => /[A-Z]/.test(p) && /[a-z]/.test(p) },
  { label: 'A number', test: (p) => /\d/.test(p) },
  { label: 'A symbol such as # @ ! $', test: (p) => /[^A-Za-z0-9\s]/.test(p) },
  { label: 'No spaces', test: (p) => p.length > 0 && !/\s/.test(p) },
]

export function isStrongEnough(password) {
  return passwordRules.every((rule) => rule.test(password))
}
