export function normalizePhone(input: string) {
  const value = input.trim().replace(/[\s()-]/g, '')
  const national = value.startsWith('+855') ? value.slice(4) : value.replace(/^0/, '')
  return /^[1-9]\d{7,8}$/.test(national) ? `+855${national}` : null
}
