const en = {
  shop: 'Shop', cart: 'Cart', search: 'Search in English or Khmer', searchAction: 'Search',
  collections: 'Collections', arrivals: 'New arrivals', headline: 'Everyday essentials',
  intro: 'Easy pieces to wear on repeat.', allProducts: 'All products', productList: 'Products',
  category: 'Category', size: 'Size', color: 'Color', sort: 'Sort', min: 'Minimum price (USD)',
  max: 'Maximum price (USD)', any: 'All', relevance: 'Relevance', newest: 'Newest',
  priceAsc: 'Price low to high', priceDesc: 'Price high to low', clear: 'Clear filters',
  noProducts: 'No products match these filters.', unavailable: 'Catalog is temporarily unavailable.',
  prev: 'Previous', next: 'Next', page: 'Page {page}', loading: 'Loading…',
  guide: 'Size guide', reviews: 'Reviews',
  noReviews: 'No reviews yet.', choose: 'Choose size and color', soldOut: 'Sold out',
  stock: '{count} in stock', add: 'Add to cart', wishlist: 'Wishlist', added: 'Added to cart.',
  error: 'Something went wrong. Please try again.', retry: 'Try again',
  noCollections: 'No collections yet.', collectionGap: 'Browse all products to see what is available.',
  signInToSave: 'Sign in to save to your wishlist.', saved: 'Saved to your wishlist.',
}

const km: typeof en = {
  shop: 'ហាង', cart: 'កន្ត្រក', search: 'ស្វែងរកជាភាសាខ្មែរ ឬអង់គ្លេស', searchAction: 'ស្វែងរក',
  collections: 'បណ្តុំសម្លៀកបំពាក់', arrivals: 'ទំនិញថ្មី', headline: 'សម្លៀកបំពាក់សម្រាប់រាល់ថ្ងៃ',
  intro: 'សម្លៀកបំពាក់ងាយស្រួលពាក់។', allProducts: 'ទំនិញទាំងអស់', productList: 'ទំនិញ',
  category: 'ប្រភេទ', size: 'ទំហំ', color: 'ពណ៌', sort: 'តម្រៀប', min: 'តម្លៃអប្បបរមា (USD)',
  max: 'តម្លៃអតិបរមា (USD)', any: 'ទាំងអស់', relevance: 'ភាពពាក់ព័ន្ធ', newest: 'ថ្មីបំផុត',
  priceAsc: 'តម្លៃពីទាបទៅខ្ពស់', priceDesc: 'តម្លៃពីខ្ពស់ទៅទាប', clear: 'សម្អាតតម្រង',
  noProducts: 'រកមិនឃើញទំនិញដែលត្រូវនឹងតម្រងទេ។', unavailable: 'កាតាឡុកមិនអាចប្រើបានជាបណ្តោះអាសន្ន។',
  prev: 'មុន', next: 'បន្ទាប់', page: 'ទំព័រ {page}', loading: 'កំពុងផ្ទុក…',
  guide: 'តារាងទំហំ', reviews: 'ការវាយតម្លៃ',
  noReviews: 'មិនទាន់មានការវាយតម្លៃទេ។', choose: 'ជ្រើសរើសទំហំ និងពណ៌', soldOut: 'អស់ពីស្តុក',
  stock: 'មាន {count} ក្នុងស្តុក', add: 'បន្ថែមទៅកន្ត្រក', wishlist: 'បញ្ជីចំណូលចិត្ត', added: 'បានបន្ថែមទៅកន្ត្រក។',
  error: 'មានបញ្ហា។ សូមព្យាយាមម្តងទៀត។', retry: 'ព្យាយាមម្តងទៀត',
  noCollections: 'មិនទាន់មានបណ្តុំសម្លៀកបំពាក់ទេ។', collectionGap: 'មើលទំនិញទាំងអស់ដើម្បីដឹងថាមានអ្វីខ្លះ។',
  signInToSave: 'ចូលគណនីដើម្បីរក្សាទុកចំណូលចិត្ត។', saved: 'បានរក្សាទុកក្នុងបញ្ជីចំណូលចិត្ត។',
}

export function messages(locale: string) {
  return locale === 'km' ? km : en
}
