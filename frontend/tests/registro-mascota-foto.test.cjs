const { test } = require("node:test");
const assert = require("node:assert/strict");
const vm = require("node:vm");
const fs = require("node:fs");
const path = require("node:path");

const root = path.join(__dirname, "..");
const script = fs.readFileSync(path.join(root, "js/registro-mascota.js"), "utf8");
const html = fs.readFileSync(path.join(root, "pages/registro-mascota.html"), "utf8");
const tick = () => new Promise((resolve) => setImmediate(resolve));

function element() {
  return {
    value: "", textContent: "", hidden: false, disabled: false, files: [], listeners: {}, attributes: {},
    addEventListener(type, callback) { this.listeners[type] = callback; },
    querySelector() { return null; },
    setAttribute(name, value) { this.attributes[name] = value; },
    removeAttribute(name) { delete this.attributes[name]; },
    replaceChildren(...children) {
      this.children = children;
      this.textContent = children.map((child) => child?.textContent || "").join("");
    },
    append() {}, focus() {}
  };
}

function setup(fetch) {
  const elements = new Map();
  const get = (selector) => {
    if (!elements.has(selector)) elements.set(selector, element());
    return elements.get(selector);
  };
  const form = get("#petRegistrationForm");
  form.elements = Object.fromEntries(["nombre", "tipo", "raza", "sexo", "edad", "foto"].map((key) => [key, element()]));
  form.elements.nombre.value = "Luna";
  form.elements.tipo.value = "Perro";
  form.elements.raza.value = "Mestiza";
  form.elements.sexo.value = "Hembra";
  form.elements.edad.value = "4";
  const button = element();
  form.querySelector = () => button;
  const originalAdd = form.addEventListener;
  form.addEventListener = originalAdd;
  const window = {
    location: {},
    VitaVetAuth: { getCurrentUser: () => ({ nombre: "Cliente", apellido: "Prueba" }) },
    VitaVetCatalogos: { cargar: async () => {} },
    VitaVetPetPhotos: { setImage: async (img, photoUrl) => { img.savedPhotoUrl = photoUrl; } },
    setTimeout(callback) { callback(); }
  };
  const context = vm.createContext({
    window, fetch, sessionStorage: { getItem: () => "client-token" }, URLSearchParams,
    URL: { createObjectURL: () => "blob:preview", revokeObjectURL() {} },
    FormData: class { append(name, value) { this[name] = value; } },
    document: {
      querySelector: get,
      getElementById: (id) => get(`#${id}`),
      createTextNode: (text) => ({ textContent: text }),
      createElement: () => ({ href: "", textContent: "" })
    }
  });
  vm.runInContext(script, context);
  return { form, button, elements, window };
}

const validFile = (name = "luna.jpg", type = "image/jpeg", size = 1024) => ({ name, type, size });

test("registro sin fotografía crea una mascota una sola vez", async () => {
  let posts = 0;
  const app = setup(async (url, options) => {
    posts++;
    assert.equal(url, "http://localhost:8080/api/mascotas");
    assert.equal(options.headers.Authorization, "Bearer client-token");
    return { status: 200, json: async () => ({ idMascota: 24, nombre: "Luna" }) };
  });
  await tick();
  await app.form.listeners.submit({ preventDefault() {} });
  assert.equal(posts, 1);
  assert.equal(app.elements.get("#petFormMessage").textContent, "Luna se registró correctamente. Volviendo a Mis mascotas.");
});

test("foto seleccionada se previsualiza y se sube al ID devuelto por el alta", async () => {
  const requests = [];
  const app = setup(async (url, options) => {
    requests.push({ url, options });
    if (options.method === "POST") return { status: 200, json: async () => ({ idMascota: 81, nombre: "Luna" }) };
    return { ok: true, status: 200, json: async () => ({ fotoUrl: "/api/mascotas/81/foto" }) };
  });
  const input = app.form.elements.foto;
  input.files = [validFile()];
  input.listeners.change();
  assert.equal(app.elements.get("#petPhotoPreview").src, "blob:preview");
  await tick();
  await app.form.listeners.submit({ preventDefault() {} });
  assert.equal(requests.length, 2);
  assert.equal(requests[1].url, "http://localhost:8080/api/mascotas/81/foto");
  assert.equal(requests[1].options.method, "PUT");
  assert.equal(requests[1].options.headers.Authorization, "Bearer client-token");
  assert.equal(requests[1].options.body.foto.name, "luna.jpg");
  assert.equal(app.elements.get("#petPhotoPreview").savedPhotoUrl, "/api/mascotas/81/foto");
});

test("rechaza tipos no permitidos y archivos mayores de 5 MB antes de registrar", async () => {
  let posts = 0;
  const app = setup(async () => { posts++; return { status: 200, json: async () => ({ idMascota: 1 }) }; });
  await tick();
  const input = app.form.elements.foto;
  for (const file of [validFile("foto.gif", "image/gif"), validFile("grande.png", "image/png", 5 * 1024 * 1024 + 1)]) {
    input.files = [file];
    input.listeners.change();
    await app.form.listeners.submit({ preventDefault() {} });
    assert.equal(posts, 0);
    assert.ok(app.elements.get("#foto-error").textContent.length > 0);
  }
});

test("si falla la subida, reintentar foto no vuelve a crear la mascota", async () => {
  let posts = 0;
  let uploads = 0;
  const app = setup(async (_url, options) => {
    if (options.method === "POST") {
      posts++;
      return { status: 200, json: async () => ({ idMascota: 42, nombre: "Luna" }) };
    }
    uploads++;
    return uploads === 1
      ? { ok: false, status: 500 }
      : { ok: true, status: 200, json: async () => ({ fotoUrl: "/api/mascotas/42/foto" }) };
  });
  const input = app.form.elements.foto;
  input.files = [validFile()];
  input.listeners.change();
  await tick();
  await app.form.listeners.submit({ preventDefault() {} });
  assert.match(app.elements.get("#petFormMessage").textContent, /se registró, pero no se pudo guardar la foto/);
  await app.form.listeners.submit({ preventDefault() {} });
  assert.equal(posts, 1);
  assert.equal(uploads, 2);
});

test("formulario incluye campo opcional, preview y acepta formatos permitidos", () => {
  assert.match(html, /id="foto" name="foto" type="file"[^>]*accept="[^"]*\.webp/);
  assert.match(html, /id="petPhotoPreview"/);
  assert.match(html, /id="foto-help"[^>]*>JPG, JPEG, PNG o WEBP\. Máximo 5 MB\./);
});
