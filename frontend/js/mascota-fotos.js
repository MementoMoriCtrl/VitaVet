/* Descarga fotografías privadas con el token de sesión y usa blobs locales en <img>. */
(() => {
  const apiOrigin = "http://localhost:8080";
  const objectUrls = new WeakMap();
  const generations = new WeakMap();
  let generation = 0;

  const setImage = async (image, photoUrl, fallbackUrl, altText) => {
    if (!image) return;
    const requestGeneration = ++generation;
    generations.set(image, requestGeneration);
    const previousUrl = objectUrls.get(image);
    if (previousUrl) URL.revokeObjectURL(previousUrl);
    objectUrls.delete(image);
    image.src = fallbackUrl;
    image.alt = altText || "Fotografía de mascota";

    const path = String(photoUrl || "");
    const token = sessionStorage.getItem("vitaVetToken");
    if (!token || !/^\/api\/mascotas\/\d+\/foto$/.test(path)) return;

    try {
      const response = await fetch(`${apiOrigin}${path}`, {
        method: "GET",
        headers: { Authorization: `Bearer ${token}` },
        cache: "no-store"
      });
      if (!response.ok) return;
      const blob = await response.blob();
      if (!["image/jpeg", "image/png"].includes(blob.type)) return;
      const objectUrl = URL.createObjectURL(blob);
      if (generations.get(image) !== requestGeneration) {
        URL.revokeObjectURL(objectUrl);
        return;
      }
      objectUrls.set(image, objectUrl);
      image.src = objectUrl;
    } catch {
      // Se conserva la imagen predeterminada si falla la descarga protegida.
    }
  };

  window.VitaVetPetPhotos = { setImage };
})();
