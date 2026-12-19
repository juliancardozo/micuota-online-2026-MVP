"""Paginas por profesion. build_public.py las arma con una sola plantilla.

Regla: solo se cuentan casos que hoy se arman con la app, igual que en landing.html.
Cada caso: titulo, situacion, pasos, cobros de ejemplo (quien, concepto, monto, estado), nota.
"""
from html import escape

ONCE = "Marcás <strong>Una sola vez</strong>."
MONTHLY = "Marcás <strong>Todos los meses</strong>."
FAQ_PRICE = ("¿Cuánto sale?", "Es gratis hasta 10 cobros pagados por mes. Desde el cobro 11, $ 590 (pesos uruguayos) por mes, cobres lo que cobres, "
             "sin comisión de MiCuota. Si cobrás con Mercado Pago, ellos descuentan la suya.")
FAQ_PAYER = ("¿Quien me paga tiene que crear una cuenta?", "En MiCuota, no. Abre el link y ve cuánto es y cómo pagarte.")

PAGES = [
    {
        "slug": "cobros-psicologia", "key": "psicologia", "name": "Psicología", "video": "psicologia",
        "title": "Cobrar sesiones de psicología por WhatsApp",
        "description": "Mandá el cobro de cada sesión por WhatsApp, sin datos clínicos, y mirá quién pagó. Con aranceles distintos por paciente. Gratis para empezar.",
        "eyebrow": "Para psicólogas, psicólogos y terapeutas",
        "h1": "Cobrá tus sesiones", "hl": "sin hablar de plata en la consulta.",
        "lead": "Termina la sesión, mandás el link y tu paciente paga cuando puede. Vos ves quién pagó.",
        "cases_title": "Así se cobra en un consultorio",
        "cases": [
            ("Una sesión", "Cobrás cada encuentro por separado.", ["Elegís a tu paciente.", "Concepto: «Sesión».", ONCE], [("Julieta", "Sesión", "$ 1.800", "")], ""),
            ("Arancel social", "No todas las personas pagan lo mismo.", ["Ponés el monto que acordaste.", "El concepto es igual para todas.", "Cada una ve solo el suyo."],
             [("Inés", "Sesión", "$ 1.800", ""), ("Pablo", "Sesión", "$ 900", "")], ""),
            ("Faltó sin avisar", "Cobrás la inasistencia, si así lo acordaron.", ["Creás un cobro aparte.", "Concepto: «Inasistencia del 12/12».", "Ponés todo el monto o una parte."],
             [("Martín", "Inasistencia del 12/12", "$ 900", "")], ""),
        ],
        "tip": ("Cuidá la privacidad", "Tu paciente ve el concepto en el link. Con «Sesión» alcanza: no escribas diagnósticos, motivos ni nada clínico."),
        "faq": [("¿Puedo cobrar una terapia de grupo?", "Sí. Creás un cobro por persona con el mismo concepto y en Clientes ves quién falta. Nadie ve el pago de los demás."),
                FAQ_PAYER, FAQ_PRICE],
    },
    {
        "slug": "cobros-musica", "key": "musica", "name": "Música", "video": "musica",
        "title": "Cobrar clases de música y toques con link o QR",
        "description": "Cobrá clases de guitarra, ensayos, talleres y señas de toques con un link o un QR, y mirá quién pagó. Gratis para empezar.",
        "eyebrow": "Para músicos, músicas y profes de instrumento",
        "h1": "Vos poné la música.", "hl": "El cobro se manda en un minuto.",
        "lead": "Clases, talleres o la seña de un toque: mandás un link o mostrás un QR, y ves quién pagó.",
        "cases_title": "Así se cobra en la música",
        "cases": [
            ("Al terminar la clase", "Tu estudiante paga antes de irse.", ["Creás el cobro de la clase.", "Tocás <strong>Mostrar QR</strong>.", "Lo escanea con la cámara del celular."],
             [("Camila", "Clase de guitarra", "$ 900", "")], ""),
            ("Paquete de clases", "Te pagan varias clases juntas.", ["Ponés cuántas son en el concepto.", "El monto es el total.", ONCE],
             [("Bruno", "4 clases de batería", "$ 3.200", "")], "Cuántas clases quedan lo llevás vos."),
            ("Seña de un toque", "Una parte ahora y el resto ese día.", ["Creás un cobro por la seña.", "Creás otro por el saldo.", "Mandás el segundo cuando corresponda."],
             [("Marcela", "Seña · Toque del 20/12", "$ 5.000", "Pagado"), ("Marcela", "Saldo · Toque del 20/12", "$ 10.000", "Sin pagar")], ""),
        ],
        "tip": ("El QR es de cada cobro", "Abre la página de pago con el monto ya puesto. Se escanea con la cámara, no desde la app del banco."),
        "faq": [("¿Sirve para un taller o un ensamble?", "Sí. Creás un cobro por persona con el mismo concepto y ves quién ya pagó."), FAQ_PAYER, FAQ_PRICE],
    },
    {
        "slug": "cobros-clases-particulares", "key": "clases", "name": "Clases particulares", "video": "clases",
        "title": "Cobrar clases particulares y cuotas mensuales",
        "description": "Cobrá clases de inglés, matemática o apoyo escolar por WhatsApp: clase suelta, cuota mensual o hermanos en un solo pago. Gratis para empezar.",
        "eyebrow": "Para profes de idiomas, apoyo escolar y más",
        "h1": "Cobrá tus clases", "hl": "sin recordar quién te debe.",
        "lead": "Mandás el link a tu estudiante o a su familia, y MiCuota te muestra quién pagó y quién falta.",
        "cases_title": "Así se cobran las clases",
        "cases": [
            ("La cuota de todos los meses", "El mismo monto, mes a mes.", ["Concepto: «Curso de inglés».", MONTHLY, "Cada mes le mandamos el cobro nuevo por email."],
             [("Mateo", "Curso de inglés", "$ 2.200", "Todos los meses")], "Para transferencia, giro o efectivo."),
            ("Hermanos, un solo pago", "Una familia, varias cuotas.", ["El cliente es quien paga.", "En el concepto ponés los nombres.", "Sumás todo en un monto."],
             [("Verónica", "Clases de Juan y Sofía", "$ 4.000", "")], ""),
            ("Clase suelta antes del examen", "Alguien viene una sola vez.", ["Agregás a la persona.", "Concepto: «Clase de matemática».", ONCE],
             [("Laura", "Clase de matemática", "$ 900", "Pagado · Efectivo")], "Si te paga en mano, tocás «Ya me pagó»."),
        ],
        "tip": ("El cliente es quien paga", "Si das clases a menores, cargá los datos de la persona adulta que paga, no los del estudiante."),
        "faq": [("¿Y si aumento la cuota?", "Abrís el cobro mensual, tocás «Dejar de cobrar todos los meses» y creás uno nuevo con el monto nuevo. Lo que ya mandaste no cambia."),
                FAQ_PAYER, FAQ_PRICE],
    },
    {
        "slug": "cobros-academias", "key": "academias", "name": "Academias", "video": None,
        "title": "Cobrar cuotas de una academia o instituto",
        "description": "Inscripción, cuota mensual, becas y hermanos: ordená los cobros de tu academia y mirá quién está al día. Gratis para empezar.",
        "eyebrow": "Para academias, institutos y talleres",
        "h1": "Las cuotas de tu academia,", "hl": "al día y a la vista.",
        "lead": "Cada familia recibe su link. Vos ves quién pagó, quién falta y a quién recordarle.",
        "cases_title": "Así se cobra en una academia",
        "cases": [
            ("Inscripción más cuota", "Un pago inicial y después la mensualidad.", ["Creás la inscripción, <strong>Una sola vez</strong>.", "Creás la cuota, <strong>Todos los meses</strong>.", "Cada una se ve por separado."],
             [("Renata", "Inscripción", "$ 1.200", "Una sola vez"), ("Renata", "Cuota de danza", "$ 2.500", "Todos los meses")], "La cuota mensual, por transferencia, giro o efectivo."),
            ("Beca o descuento", "No todas las familias pagan lo mismo.", ["Ponés el monto de cada una.", "El concepto es igual para el grupo.", "Nadie ve lo que paga otra persona."],
             [("Ana", "Cuota de danza", "$ 2.500", ""), ("Diego", "Cuota de danza", "$ 1.250", "")], ""),
            ("Quién está al día", "Fin de mes, sin planilla.", ["Abrís <strong>Clientes</strong>.", "Ves quién pagó y quién falta.", "Tocás <strong>Recordar</strong> y sale el WhatsApp."],
             [("Sofía", "Cuota de danza", "$ 2.500", "Pagado"), ("Lucas", "Cuota de danza", "$ 2.500", "Sin pagar")], ""),
        ],
        "tip": ("Empezá con un grupo", "Cargá primero un solo grupo y cobrá un mes. Cuando te resulte cómodo, sumás el resto."),
        "faq": [("¿Pueden usarla varias personas de la academia?", "Hoy cada cuenta está pensada para una persona. Si en tu academia cobran varias, <a href=\"mailto:hola@micuota.online?subject=Academia\">escribinos</a> y vemos tu caso."),
                FAQ_PAYER, FAQ_PRICE],
    },
]


def _case(title, situation, steps, charges, note):
    rows = "".join(
        f'<li><span class="cp-who">{who}</span><span class="cp-what">{what}</span><strong class="cp-amount">{amount}</strong>'
        + (f'<span class="cp-tag{" is-paid" if tag.startswith("Pagado") else ""}">{tag}</span>' if tag else "") + "</li>"
        for who, what, amount, tag in charges)
    return f"""
            <article class="case">
              <h3>{title}</h3>
              <p class="muted">{situation}</p>
              <ol>{"".join(f"<li>{step}</li>" for step in steps)}</ol>
              <p class="cp-label">{"Así queda el cobro" if len(charges) == 1 else "Así quedan los cobros"}</p>
              <ul class="case-preview">{rows}</ul>{f'<p class="case-note">{note}</p>' if note else ""}
            </article>"""


def render(page):
    url = f"https://micuota.online/{page['slug']}"
    title, description = escape(page["title"]), escape(page["description"])
    video = "" if not page["video"] else f"""
          <div class="prof-video">
            <video controls muted playsinline preload="none" width="360" height="640" poster="/assets/videos/{page['video']}.jpg" aria-label="Video sin sonido: {title}, paso a paso">
              <source src="/assets/videos/{page['video']}.mp4" type="video/mp4" />
            </video>
            <p class="hint center">Miralo en 45 segundos, sin sonido. Los datos son de ejemplo.</p>
          </div>"""
    others = "".join(f'<a href="/{other["slug"]}">{other["name"]}</a>' for other in PAGES if other is not page)
    return f"""<!doctype html>
<html lang="es" data-origen="{page['key']}">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0, viewport-fit=cover" />
    <title>{title} | MiCuota</title>
    <meta name="description" content="{description}" />
    <meta name="robots" content="index,follow,max-image-preview:large" />
    <link rel="canonical" href="{url}" />
    <meta property="og:type" content="website" />
    <meta property="og:site_name" content="MiCuota" />
    <meta property="og:locale" content="es_UY" />
    <meta property="og:title" content="{title}" />
    <meta property="og:description" content="{description}" />
    <meta property="og:url" content="{url}" />
    <meta property="og:image" content="https://micuota.online/assets/micuota-mate-logo.png" />
    <meta name="twitter:card" content="summary_large_image" />
    <meta name="theme-color" content="#0b6b4d" />
    <link rel="icon" type="image/png" href="/assets/micuota-mate-mark.png" />
    <link rel="apple-touch-icon" href="/assets/micuota-mate-mark.png" />
    <link rel="preconnect" href="https://fonts.googleapis.com" />
    <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin />
    <link href="https://fonts.googleapis.com/css2?family=Atkinson+Hyperlegible:wght@400;700&family=Bricolage+Grotesque:opsz,wght@12..96,600..800&display=swap" rel="stylesheet" />
    <link rel="stylesheet" href="/mc.css" />
    <link rel="stylesheet" href="/landing.css" />
    <script src="/origen.js" defer></script>
  </head>
  <body>
    <a class="skip-link" href="#contenido">Ir al contenido</a>
    <header class="lp-nav">
      <div class="container row-between">
        <a class="brand" href="/landing.html"><img src="/assets/micuota-mate-mark.png" alt="" width="36" height="36" />MiCuota</a>
        <nav class="row" aria-label="Principal">
          <a class="lp-nav-link" href="/landing.html#casos">Más casos</a>
          <a class="lp-nav-link" href="/landing.html#precio">Precio</a>
          <a class="btn btn-sm" href="/cuenta.html#entrar">Entrar</a>
        </nav>
      </div>
    </header>

    <main id="contenido">
      <section class="hero">
        <div class="container {'hero-grid' if video else 'center prof-center'}">
          <div class="hero-copy">
            <p class="eyebrow">{page['eyebrow']}</p>
            <h1>{page['h1']} <span class="hl">{page['hl']}</span></h1>
            <p class="lead">{page['lead']}</p>
            <div class="hero-cta"><a class="btn btn-primary btn-lg" href="/cuenta.html#crear">Empezar gratis</a></div>
            <ul class="ticks" aria-label="Ventajas">
              <li>Gratis para empezar, sin tarjeta</li>
              <li>La plata va directo a vos</li>
              <li>0% de comisión de MiCuota</li>
            </ul>
          </div>{video}
        </div>
      </section>

      <section class="section section-soft">
        <div class="container">
          <h2 class="center">{page['cases_title']}</h2>
          <div class="case-grid prof-cases">{"".join(_case(*case) for case in page['cases'])}
          </div>
          <div class="case-missing">
            <p><strong>{page['tip'][0]}.</strong> {page['tip'][1]}</p>
            <a class="btn" href="/landing.html#casos">Ver más casos</a>
          </div>
        </div>
      </section>

      <section class="section">
        <div class="container narrow">
          <h2 class="center">Preguntas frecuentes</h2>
          <div class="faq">{"".join(f"<details><summary>{q}</summary><p>{a}</p></details>" for q, a in page['faq'])}</div>
        </div>
      </section>

      <section class="final-cta">
        <div class="container center">
          <h2>Mandá tu primer cobro hoy.</h2>
          <p class="lead-sm">Gratis hasta 10 cobros pagados por mes.</p>
          <a class="btn btn-lg btn-on-brand" href="/cuenta.html#crear">Empezar gratis</a>
        </div>
      </section>
    </main>

    <footer class="lp-footer">
      <div class="container row-between">
        <nav class="row small" aria-label="Otras profesiones">{others}</nav>
        <nav class="row small" aria-label="Pie de página">
          <a href="/privacy.html">Privacidad</a>
          <a href="mailto:hola@micuota.online">hola@micuota.online</a>
        </nav>
      </div>
    </footer>
  </body>
</html>
"""
