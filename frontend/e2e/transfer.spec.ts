import { expect, test } from '@playwright/test'

test('double-clicking Send moves money exactly once', async ({ page }) => {
  const email = `e2e-${Date.now()}@example.com`

  // Register
  await page.goto('/')
  await page.getByRole('button', { name: 'Need an account? Register' }).click()
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password (8+ characters)').fill('password123')
  await page.getByRole('button', { name: 'Register', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Accounts' })).toBeVisible()

  // Two accounts
  for (const name of ['Asha', 'Savings']) {
    await page.getByPlaceholder('Account name').fill(name)
    await page.getByRole('button', { name: 'Create account' }).click()
    await expect(page.locator('li', { hasText: name })).toBeVisible()
  }

  // Deposit 100.00 into Asha
  const depositForm = page.locator('form', { has: page.getByRole('heading', { name: 'Deposit' }) })
  await depositForm.getByPlaceholder('Amount, e.g. 25.00').fill('100.00')
  await depositForm.getByRole('button', { name: 'Deposit' }).click()
  const asha = page.locator('li', { hasText: 'Asha' })
  await expect(asha).toContainText('$100.00')

  // Read Savings' ID from its card
  const idLine = await page.locator('li', { hasText: 'Savings' }).getByText(/^ID: /).textContent()
  const savingsId = idLine!.replace('ID: ', '').trim()

  // Slow the transfer request down so the second click lands while the first is in flight
  await page.route('**/v1/transfers', async route => {
    await new Promise(r => setTimeout(r, 1000))
    await route.continue()
  })

  const transferForm = page.locator('form', { has: page.getByRole('heading', { name: 'Transfer' }) })
  await transferForm.getByPlaceholder('Destination account ID').fill(savingsId)
  await transferForm.getByPlaceholder('Amount, e.g. 25.00').fill('10.00')
  await transferForm.getByRole('button', { name: 'Send' }).dblclick()

  // 100.00 - 10.00, not 80.00
  await expect(asha).toContainText('$90.00')
  await expect(page.locator('li', { hasText: 'Savings' })).toContainText('$10.00')
})
