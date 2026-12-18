export const adminAccess = '__Host-bh-admin-access'
export const adminRefresh = '__Host-bh-admin-refresh'
export const adminIdle = '__Host-bh-admin-idle'
export const idleSeconds = 15 * 60
export const adminCookie = { httpOnly: true, secure: true, sameSite: 'strict', path: '/' } as const
