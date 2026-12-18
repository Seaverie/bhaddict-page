import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, test } from 'vitest'
import { Gallery } from '../../apps/storefront/app/[locale]/products/[slug]/gallery'

afterEach(cleanup)

test('the product gallery eagerly loads the main image and changes views with an accessible control', () => {
  render(<Gallery label="Black cotton T-shirt" locale="en" images={['/products/front.png', '/products/detail.png']} />)
  const main = screen.getByAltText('Black cotton T-shirt')
  expect(main.getAttribute('loading')).toBe('eager')
  expect(main.getAttribute('src')).toContain('front.png')
  const detail = screen.getByRole('button', { name: 'Image 2' })
  fireEvent.click(detail)
  expect(detail.getAttribute('aria-pressed')).toBe('true')
  expect(main.getAttribute('src')).toContain('detail.png')
})
