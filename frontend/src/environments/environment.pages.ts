export const environment = {
  production: true,
  mode: 'static' as 'api' | 'static',
  apiUrl: '',
  staticDataUrl: 'assets/data',
  pageSize: 6,
  features: {
    auth: false,
    agentChat: false
  }
};
