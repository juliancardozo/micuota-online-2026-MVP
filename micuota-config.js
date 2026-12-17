(function () {
  const isLocalhost = window.location.hostname === "localhost" || window.location.hostname === "127.0.0.1";
  // ?apiBase= solo vale en localhost: en el sitio publico un link armado podria mandar la sesion a otro servidor.
  const apiBaseParam = isLocalhost ? new URLSearchParams(window.location.search).get("apiBase") : null;
  if (!isLocalhost) localStorage.removeItem("micuota.apiBase");
  if (apiBaseParam === "clear") {
    localStorage.removeItem("micuota.apiBase");
  } else if (apiBaseParam) {
    localStorage.setItem("micuota.apiBase", apiBaseParam);
  }

  const configuredApiBase =
    window.__MICUOTA_API_BASE__ ||
    (apiBaseParam && apiBaseParam !== "clear" ? apiBaseParam : "") ||
    localStorage.getItem("micuota.apiBase") ||
    document.querySelector('meta[name="micuota-api-base"]')?.getAttribute("content");
  // Servicio micuota-api de Render (render.yaml). Si cambia, cambiar tambien chatbot.js, session-telemetry.js y la CSP de netlify.toml.
  // Para usar un backend local: abri cualquier pagina con ?apiBase=http://localhost:8080 (se recuerda; ?apiBase=clear lo borra).
  const PRODUCTION_API_BASE = "https://micuota-api.onrender.com";
  const LOCAL_DEV_API_BASE = "https://micuota-api.onrender.com";
  const defaultApiBase = isLocalhost ? LOCAL_DEV_API_BASE : PRODUCTION_API_BASE;
  const apiBase = (configuredApiBase || defaultApiBase).replace(/\/$/, "");

  window.__MICUOTA_API_BASE__ = apiBase;
  window.MicuotaConfig = {
    apiBase,
    hasApiBase: Boolean(apiBase)
  };

  async function parseBody(response) {
    const text = await response.text();
    if (!text) return null;

    const contentType = response.headers.get("content-type") || "";
    if (contentType.includes("application/json")) {
      try {
        return JSON.parse(text);
      } catch (_error) {
        throw new Error("La API devolvio JSON incompleto. Intenta nuevamente.");
      }
    }

    return { error: `La API devolvio una respuesta no JSON (${response.status}).` };
  }

  async function request(path, options = {}) {
    if (!apiBase) {
      throw new Error(
        "Backend no configurado. En localhost abri esta pagina con ?apiBase=http://localhost:8080."
      );
    }

    let response;
    try {
      response = await fetch(`${apiBase}${path}`, options);
    } catch (_error) {
      const networkError = new Error("No pudimos conectar con MiCuota. Revisa tu conexion e intenta de nuevo.");
      networkError.network = true;
      throw networkError;
    }

    const data = await parseBody(response);
    if (!response.ok) {
      const apiError = new Error((data && data.error) || `Error de API (${response.status})`);
      apiError.status = response.status;
      throw apiError;
    }
    return data || {};
  }

  window.MicuotaApi = { request };
})();
