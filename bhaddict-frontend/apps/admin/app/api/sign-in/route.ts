import { privateJson, sameOriginPost } from '@bhaddict/ui/security'
import { staffLogin } from '../../../lib/staff-login'

export async function POST(request: Request) {
  if (!sameOriginPost(request)) return privateJson({ ok: false }, 403)
  try {
    return privateJson(await staffLogin(await request.json()))
  } catch {
    return privateJson({ ok: false }, 400)
  }
}
