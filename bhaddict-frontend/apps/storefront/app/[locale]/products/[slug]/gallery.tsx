'use client'

import Image from 'next/image'
import { useState } from 'react'

export function Gallery({ images, label, locale }: { images: string[]; label: string; locale: string }) {
  const [selected, setSelected] = useState(0)
  if (!images.length) return <div className="cover grid place-content-center p-4 text-center">{label}</div>
  return <div className="stack">
    <Image unoptimized className="cover" src={images[selected]} alt={label} width={640} height={800} loading="eager" />
    {images.length > 1 && <div className="row" aria-label={locale === 'km' ? 'រូបភាពទំនិញ' : 'Product images'}>
      {images.map((image, index) => <button key={image} type="button"
        aria-label={`${locale === 'km' ? 'រូបភាព' : 'Image'} ${index + 1}`} aria-pressed={selected === index}
        onClick={() => setSelected(index)} className={selected === index ? 'primary' : undefined}>
        <Image unoptimized src={image.replace(/\.webp$/, '-thumb.webp')} alt="" width={48} height={60} loading="lazy" />
      </button>)}
    </div>}
  </div>
}
