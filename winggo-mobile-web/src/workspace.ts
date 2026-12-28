const defaultPort = import.meta.env.VITE_API_TARGET === 'http://127.0.0.1:8081' ? '5175' : '5173'
export const workspaceEntry = import.meta.env.DEV
  ? `${location.protocol}//${location.hostname}:${import.meta.env.VITE_WORKSPACE_PORT || defaultPort}/login?switch=1`
  : '/login?switch=1'
