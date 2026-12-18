import { getRequestConfig } from 'next-intl/server'
import { messages } from '../lib/messages'

export default getRequestConfig(async ({ requestLocale }) => {
  const locale = await requestLocale === 'km' ? 'km' : 'en'
  return { locale, messages: messages(locale), timeZone: 'Asia/Phnom_Penh' }
})
