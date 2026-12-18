import { cleanup, render, screen } from '@testing-library/react'
import { Price } from '@bhaddict/ui'
import { afterEach, expect, test } from 'vitest'

afterEach(cleanup)

test('an invalid language tag falls back to English currency formatting', () => {
  render(<Price amount={12.5} locale="favicon.ico" />)
  expect(screen.getByText('$12.50')).toBeTruthy()
})
