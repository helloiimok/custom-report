let clearMenuSession: (() => void) | undefined

export function setMenuSessionClearHandler(handler: () => void) {
  clearMenuSession = handler
}

export function clearMenuSessionState() {
  clearMenuSession?.()
}
