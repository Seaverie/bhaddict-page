import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, expect, test } from 'vitest'
import { ProductCards } from '../../apps/storefront/lib/catalog-ui'

afterEach(cleanup)

test('shows server prices in both currencies and loads the first cover eagerly', () => {
  render(<ProductCards locale="en" eagerFirst items={[
    { id: 'a', slug: 'black-cotton-t-shirt', nameEn: 'Black cotton T-shirt', nameKm: 'អាវយឺតពណ៌ខ្មៅ', minPriceUsd: 14, minPriceKhr: 57400 },
    { id: 'b', slug: 'straight-leg-trousers', nameEn: 'Straight-leg trousers', nameKm: 'ខោជើងវែង' },
  ]} />)
  expect(screen.getByText('$14.00')).toBeTruthy()
  expect(screen.getByText(/57,400/)).toBeTruthy()
  expect(screen.getByAltText('Black cotton T-shirt').getAttribute('loading')).toBe('eager')
  expect(screen.getByAltText('Straight-leg trousers').getAttribute('loading')).toBe('lazy')
})
