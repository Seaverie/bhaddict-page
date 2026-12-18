import { privateJson, sameOriginPost } from '@bhaddict/ui/security'
import { z } from 'zod'
import { actions } from '../../../lib/access'
import { performAdminAction } from '../../../lib/admin-mutation'

const metadata = z.object({
  action: z.enum(actions),
  path: z.record(z.string(), z.string()),
  requestId: z.uuid(),
})

export async function POST(request: Request) {
  if (!sameOriginPost(request)) return privateJson({ ok: false }, 403)
  try {
    const form = await request.formData()
    const info = metadata.parse(JSON.parse(String(form.get('__operation'))))
    form.delete('__operation')
    return privateJson(await performAdminAction(info.action, info.path, form, info.requestId))
  } catch {
    return privateJson({ ok: false }, 400)
  }
}
