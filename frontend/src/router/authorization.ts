export interface AuthorizationRouteMeta {
  public?: boolean
  admin?: boolean
  platform?: boolean
  defaultTenant?: boolean
  passwordChange?: boolean
}

export function authorizeNavigation(
  to: { meta: AuthorizationRouteMeta },
  hasToken: boolean,
  roles: string[],
  tenantCode = 'default',
  tenantMode: 'SINGLE' | 'PLATFORM' = 'PLATFORM',
  mustChangePassword = false
) {
  if (to.meta.public) return true
  if (!hasToken) return '/login'
  if (mustChangePassword && !to.meta.passwordChange) return '/change-password'
  if (to.meta.passwordChange) return mustChangePassword ? true : '/home'
  if (to.meta.defaultTenant && tenantCode !== 'default') return '/home'
  if (to.meta.platform && (
    tenantMode === 'SINGLE'
    || !(tenantCode === 'default' && roles.includes('PLATFORM_OPERATOR'))
  )) return '/home'
  if (to.meta.admin && !roles.includes('SUPER_ADMIN')) return '/home'
  return true
}
