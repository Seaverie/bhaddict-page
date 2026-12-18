import { privateJson, sameOriginPost } from '@bhaddict/ui/security'
import { requestPhone, verifyPhone, quoteOrder, placeOrder } from '../../../lib/checkout-requests'

const operations = { requestPhone, verifyPhone, quoteOrder, placeOrder }

export async function POST(request: Request) {
  if (!sameOriginPost(request)) return privateJson(null, 403)
  try {
    const [name, ...args] = await request.json()
    if (typeof name !== 'string' || !Object.hasOwn(operations, name)) return privateJson(null, 400)
    const operation = operations[name as keyof typeof operations] as (...input: unknown[]) => Promise<unknown>
    return privateJson(await operation(...args) ?? null)
  } catch { return privateJson(null, 400) }
}
