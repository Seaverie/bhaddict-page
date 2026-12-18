import { readFile, writeFile } from 'node:fs/promises'

const snapshot = new URL('../packages/api-client/openapi/bhaddict.json', import.meta.url)
const output = new URL('../packages/api-client/src/generated.ts', import.meta.url)
const methods = new Set(['get', 'post', 'put', 'patch', 'delete', 'head', 'options', 'trace'])
const quote = JSON.stringify

function schemaType(schema) {
  if (!schema) return 'unknown'
  if (schema.$ref) {
    const prefix = '#/components/schemas/'
    if (!schema.$ref.startsWith(prefix)) throw new Error('Unsupported schema reference')
    return `Schemas[${quote(schema.$ref.slice(prefix.length))}]`
  }
  if (schema.enum) return schema.enum.map(value => quote(value)).join(' | ')
  if (schema.oneOf || schema.anyOf) return (schema.oneOf ?? schema.anyOf).map(schemaType).join(' | ')
  if (schema.allOf) return schema.allOf.map(part => `(${schemaType(part)})`).join(' & ')
  if (Array.isArray(schema.type)) {
    return schema.type.map(type => schemaType({ ...schema, type })).join(' | ')
  }
  switch (schema.type) {
    case 'string': return schema.format === 'binary' ? 'Blob' : 'string'
    case 'integer':
    case 'number': return 'number'
    case 'boolean': return 'boolean'
    case 'null': return 'null'
    case 'array': return `Array<${schemaType(schema.items)}>`
    case 'object': {
      const fields = Object.entries(schema.properties ?? {}).map(([key, value]) =>
        `${quote(key)}${schema.required?.includes(key) ? '' : '?'}: ${schemaType(value)}`)
      if (schema.additionalProperties) {
        fields.push(`[key: string]: ${schemaType(schema.additionalProperties === true ? undefined : schema.additionalProperties)}`)
      }
      return `{ ${fields.join('; ')} }`
    }
    default: throw new Error(`Unsupported schema: ${quote(schema)}`)
  }
}

const specText = process.argv.includes('--refresh')
  ? await (async () => {
      const response = await fetch(new URL('/v3/api-docs', process.env.BHADDICT_API_ORIGIN ?? 'http://localhost:8080'))
      if (!response.ok) throw new Error(`OpenAPI fetch failed: ${response.status}`)
      return await response.text()
    })()
  : await readFile(snapshot, 'utf8')
const spec = JSON.parse(specText)
if (!spec.openapi?.startsWith('3.1.') || !spec.paths || !spec.components?.schemas) {
  throw new Error('Expected an OpenAPI 3.1 document with paths and schemas')
}

const schemas = Object.entries(spec.components.schemas)
  .map(([name, schema]) => `  ${quote(name)}: ${schemaType(schema)}`)
const operations = []
const routes = {}

for (const [path, pathItem] of Object.entries(spec.paths)) {
  for (const [method, operation] of Object.entries(pathItem)) {
    if (!methods.has(method)) continue
    const id = operation.operationId
    if (!id || Object.hasOwn(routes, id)) throw new Error(`Missing or duplicate operation ID: ${id}`)
    const parameters = new Map()
    for (const parameter of [...(pathItem.parameters ?? []), ...(operation.parameters ?? [])]) {
      if (!['path', 'query', 'header'].includes(parameter.in)) throw new Error('Unsupported parameter location')
      parameters.set(`${parameter.in}:${parameter.name}`, parameter)
    }
    const fields = []
    for (const group of ['path', 'query', 'header']) {
      const members = [...parameters.values()].filter(parameter => parameter.in === group)
      if (members.length === 0) continue
      const values = members.map(({ name, required, schema }) =>
        `${quote(name)}${required ? '' : '?'}: ${schemaType(schema)}`)
      fields.push(`${group}${members.some(parameter => parameter.required) ? '' : '?'}: { ${values.join('; ')} }`)
    }
    const body = Object.entries(operation.requestBody?.content ?? {})
    if (body.length > 1) throw new Error(`Multiple request formats: ${id}`)
    const [media, content] = body[0] ?? []
    if (media) {
      if (!['application/json', 'multipart/form-data'].includes(media)) throw new Error(`Unsupported request format: ${media}`)
      fields.push(`body${operation.requestBody.required ? '' : '?'}: ${schemaType(content.schema)}`)
    }
    const responses = Object.entries(operation.responses).filter(([status]) => /^2\d\d$/.test(status))
    if (responses.length === 0) throw new Error(`No success response: ${id}`)
    const results = responses.map(([status, response]) => {
      const variants = Object.values(response.content ?? {})
      const data = variants.length ? variants.map(entry => schemaType(entry.schema)).join(' | ') : 'undefined'
      return `{ status: ${status}; data: ${data}; headers: Headers }`
    })
    operations.push(`  ${quote(id)}: { input: { ${fields.join('; ')} }; result: ${results.join(' | ')} }`)
    routes[id] = { path, method: method.toUpperCase(), media, jsonStatuses: responses.filter(([, res]) => res.content).map(([status]) => Number(status)) }
  }
}

const generated = [
  '// Generated from openapi/bhaddict.json by scripts/generate-api.mjs.',
  'export interface Schemas {', ...schemas, '}', '',
  'export interface Operations {', ...operations, '}', '',
  'interface Route { path: string; method: string; media?: string; jsonStatuses: number[] }', '',
  `export const routes: Record<keyof Operations, Route> = ${JSON.stringify(routes, null, 2)}`, '',
].join('\n')
if (process.argv.includes('--check')) {
  if (await readFile(output, 'utf8') !== generated) throw new Error('Generated API client is out of date')
} else {
  await writeFile(output, generated)
  if (process.argv.includes('--refresh')) await writeFile(snapshot, JSON.stringify(spec, null, 2) + '\n')
}
console.log(`${operations.length} operations, ${schemas.length} schemas`)
