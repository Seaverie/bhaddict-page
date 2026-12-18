import { mkdir, readFile, rename, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'
import { randomUUID } from 'node:crypto'
import { z } from 'zod'
import { backend } from './backend'

function file(orderId: string) {
  return resolve(process.env.BHADDICT_SHIPMENT_INDEX_DIR ?? '.bhaddict-data', `${z.uuid().parse(orderId)}.shipment`)
}

export async function rememberShipment(orderId: string, shipmentId: string) {
  const target = file(orderId)
  await mkdir(resolve(target, '..'), { recursive: true })
  const temporary = `${target}.${randomUUID()}.tmp`
  await writeFile(temporary, z.uuid().parse(shipmentId))
  await rename(temporary, target)
}

export async function shipmentForOrder(orderId: string, headers: HeadersInit) {
  let id: string
  try { id = await readFile(file(orderId), 'utf8') }
  catch (error) { if ((error as NodeJS.ErrnoException).code === 'ENOENT') return null; throw error }
  const { data } = await backend.request('shipment', { path: { id } }, { headers })
  if (data.orderId !== orderId) throw new Error('Shipment does not match order')
  return data
}

export async function hasShipment(orderId: string) {
  try {
    return z.uuid().safeParse(await readFile(file(orderId), 'utf8')).success
  } catch { return false }
}
