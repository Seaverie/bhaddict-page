import { z } from 'zod'
import { api } from '../../../lib/catalog'

export async function GET(request: Request) {
  const parent = new URL(request.url).searchParams.get('parent')
  if (parent && !z.uuid().safeParse(parent).success) return new Response(null, { status: 400 })
  try {
    const { data } = await api.request('locations', { query: { parentId: parent ?? undefined } })
    return Response.json(data)
  } catch {
    return new Response(null, { status: 503 })
  }
}
