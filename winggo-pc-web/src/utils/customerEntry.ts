export const customerEntry = import.meta.env.DEV
  ? `${location.protocol}//${location.hostname}:5174/login?switch=1`
  : '/m/login?switch=1'
