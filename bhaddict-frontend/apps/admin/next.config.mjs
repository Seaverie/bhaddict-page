import createNextIntlPlugin from 'next-intl/plugin'

export default createNextIntlPlugin()({
  distDir: process.env.BHADDICT_DEV_SECURITY_TEST === '1' ? '.next/security-test' : '.next',
  transpilePackages: ['@bhaddict/api-client', '@bhaddict/ui'],
  poweredByHeader: false,
  experimental: { useTypeScriptCli: false, workerThreads: true, agentUpgrade: false, serverActions: { bodySizeLimit: '11mb' } },
  agentRules: false,
})
