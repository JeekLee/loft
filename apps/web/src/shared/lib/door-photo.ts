/** Stored 20×20 photos retain their original pixel-art rendering. */
export const isLegacyDoorPhoto = (image: { naturalWidth: number; naturalHeight: number }) =>
  image.naturalWidth === 20 && image.naturalHeight === 20;
