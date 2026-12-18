import spec from '../../../packages/api-client/openapi/bhaddict.json'
import { z } from 'zod'
import { actions, sensitive, type Action } from './access'

type Schema = {
  $ref?: string
  type?: string | string[]
  format?: string
  enum?: (string | null)[]
  properties?: Record<string, Schema>
  items?: Schema
  oneOf?: Schema[]
  required?: string[]
  minLength?: number
  maxLength?: number
  minimum?: number
  maximum?: number
}
type Endpoint = {
  operationId: string
  parameters?: { name: string; in: 'path' | 'query' | 'header'; required?: boolean; schema: Schema }[]
  requestBody?: { content: Record<string, { schema: Schema }> }
}
export type Field = { name: string; label: string; input: 'text' | 'number' | 'boolean' | 'select' | 'file' | 'long' | 'date'; required: boolean; choices?: string[] }

const definitions = Object.fromEntries(Object.entries(spec.paths).flatMap(([path, operations]) =>
  Object.values(operations).filter(entry => (actions as readonly string[]).includes(entry.operationId))
    .map(operation => [operation.operationId, { operation: operation as Endpoint, path }]))) as
    Record<Action, { operation: Endpoint; path: string }>
const schemas: Record<string, Schema> = spec.components.schemas
const confirmation = new Set<Action>([
  'adminCancel', 'collect', 'resolve', 'removeProduct', 'removeVariant', 'removeImage', 'removeTerm', 'adjust',
  'archivePromotion', 'archiveCoupon', 'changeDelivery', 'changeRate', 'approve', 'settle', 'changeRole', 'inspect',
  'transition', 'decide', 'moderate', 'reconcile',
  'event', 'createProduct', 'updateProduct', 'createVariant', 'updateVariant',
  'createPromotion', 'updatePromotion', 'createCoupon', 'updateCoupon',
])

function resolve(schema: Schema): Schema {
  return schema.$ref ? schemas[schema.$ref.split('/').at(-1) ?? ''] : schema
}

function kind(schema: Schema) {
  return Array.isArray(schema.type) ? schema.type.find(value => value !== 'null') : schema.type
}

function label(name: string) {
  const value = name.replace(/([a-z])([A-Z])/g, '$1 $2')
  return value.charAt(0).toUpperCase() + value.slice(1)
}

function field(name: string, schema: Schema, required: boolean): Field {
  const type = kind(schema)
  const choices = schema.enum?.filter(value => value !== null)
  return { name, label: label(name), required, choices, input: choices ? 'select' : schema.format === 'binary' ? 'file'
    : type === 'boolean' ? 'boolean' : type === 'number' || type === 'integer' ? 'number'
      : schema.format === 'date-time' ? 'date' : type === 'array' || type === 'object' || /description|details|reason|note/i.test(name) ? 'long' : 'text' }
}

function bodySchema(operation: Endpoint) {
  const schema = Object.values(operation.requestBody?.content ?? {})[0]?.schema
  return schema ? resolve(schema) : undefined
}

export function actionForm(action: Action, path: Record<string, string> = {}) {
  const { operation } = definitions[action]
  const body = bodySchema(operation)
  return {
    action, path, confirmation: confirmation.has(action), password: sensitive.has(action),
    fields: [
      ...(operation.parameters ?? []).filter(parameter => parameter.in !== 'header' && !(parameter.name in path))
        .map(parameter => field(parameter.name, parameter.schema, Boolean(parameter.required))),
      ...Object.entries(body?.properties ?? {}).map(([name, schema]) => field(name, schema, Boolean(body?.required?.includes(name)))),
    ],
  }
}

function parse(value: FormDataEntryValue | null, schema: Schema, required: boolean): unknown {
  if (value === null || value === '') {
    if (required) throw new Error('Missing required field')
    return undefined
  }
  if (schema.format === 'binary') {
    if (!(value instanceof File) || value.size === 0 || value.size > 10 * 1024 * 1024) throw new Error('Invalid image')
    return value
  }
  if (typeof value !== 'string' || value.length > 100_000) throw new Error('Invalid field')
  if (schema.enum && !schema.enum.includes(value)) throw new Error('Invalid option')
  if (schema.format === 'uuid') return z.uuid().parse(value)
  if (schema.format === 'date-time') return new Date(z.string().min(1).parse(value) + (value.length === 16 ? '+07:00' : '')).toISOString()
  if (kind(schema) === 'boolean') return z.enum(['true', 'false']).parse(value) === 'true'
  if (kind(schema) === 'number' || kind(schema) === 'integer') {
    let number = z.number().min(schema.minimum ?? -Number.MAX_SAFE_INTEGER).max(schema.maximum ?? Number.MAX_SAFE_INTEGER)
    if (kind(schema) === 'integer') number = number.int()
    return number.parse(Number(value))
  }
  if (kind(schema) === 'array') {
    if (kind(schema.items ?? {}) === 'string') return value.split(',').map(item => parse(item.trim(), schema.items ?? {}, true))
    return z.array(z.record(z.string(), z.unknown())).parse(JSON.parse(value))
  }
  return z.string().min(schema.minLength ?? 0).max(schema.maxLength ?? 100_000).parse(value)
}

export function mutationInput(action: Action, route: Record<string, string>, form: FormData, requestId: string) {
  const { operation } = definitions[action]
  const path: Record<string, unknown> = {}
  const query: Record<string, unknown> = {}
  const header: Record<string, string> = {}
  for (const parameter of operation.parameters ?? []) {
    if (parameter.in === 'header') {
      if (parameter.name === 'Idempotency-Key') header[parameter.name] = z.uuid().parse(requestId)
      continue
    }
    const value = parse(route[parameter.name] ?? form.get(parameter.name), parameter.schema, Boolean(parameter.required))
    if (parameter.name === 'kind' && !['categories', 'brands', 'collections', 'sizes', 'colors', 'size-guides'].includes(String(value))) throw new Error('Invalid section')
    if (value !== undefined) (parameter.in === 'path' ? path : query)[parameter.name] = value
  }
  const schema = bodySchema(operation)
  const body = schema && Object.fromEntries(Object.entries(schema.properties ?? {}).flatMap(([name, definition]) => {
    const value = parse(form.get(name), definition, Boolean(schema.required?.includes(name)))
    return value === undefined ? [] : [[name, value]]
  }))
  return { path, query, header, body }
}
