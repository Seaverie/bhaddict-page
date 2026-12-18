import { ApiError } from '@bhaddict/api-client'
import { z } from 'zod'
import { api } from '../../../../../lib/catalog'
import { orderSession } from '../../../../../lib/order-session'

export async function GET(_request: Request, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params
  if (!z.uuid().safeParse(id).success) return new Response(null, { status: 400 })
  const { headers, header } = await orderSession(id)
  try {
    const { data } = await api.request('view', { path: { id }, header }, { headers })
    return Response.json(data, { headers: { 'Cache-Control': 'no-store' } })
  } catch (error) {
    return new Response(null, { status: error instanceof ApiError ? error.status : 503 })
  }
}
