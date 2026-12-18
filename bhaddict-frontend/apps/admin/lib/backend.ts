import { createApiClient } from '@bhaddict/api-client'

export const backend = createApiClient({ baseUrl: process.env.BHADDICT_API_ORIGIN ?? 'http://localhost:8080' })
