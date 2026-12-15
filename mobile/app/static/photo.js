'use strict'
async function preparePhoto(file) {
  const image = new Image()
  const objectUrl = URL.createObjectURL(file)
  try {
    image.src = objectUrl
    await image.decode()
    const scale = Math.min(1, 1000 / Math.max(image.naturalWidth, image.naturalHeight))
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(image.naturalWidth * scale))
    canvas.height = Math.max(1, Math.round(image.naturalHeight * scale))
    canvas.getContext('2d').drawImage(image, 0, 0, canvas.width, canvas.height)
    for (const quality of [.85, .7, .5]) {
      const data = canvas.toDataURL('image/jpeg', quality)
      if (data.length < 1100000 && data.startsWith('data:image/jpeg;base64,')) return data
    }
    throw Error('照片太大，请换一张。')
  } finally {
    URL.revokeObjectURL(objectUrl)
  }
}
