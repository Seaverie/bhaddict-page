import { getRequestConfig } from 'next-intl/server'

export default getRequestConfig(async ({ requestLocale }) => ({
  locale: await requestLocale === 'km' ? 'km' : 'en',
  messages: {},
  timeZone: 'Asia/Phnom_Penh',
}))
