export const environment = {
  production: true,
  mode: 'api' as 'api' | 'static',
  apiUrl: '',
  staticDataUrl: 'assets/data',
  pageSize: 6,
  features: {
    auth: true,
    agentChat: true
  }
};
