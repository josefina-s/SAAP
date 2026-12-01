"""Prueba la conexion con la API de Kimi (Moonshot AI) usando la configuracion del .env.

Uso (desde la raiz del repositorio):
    python scripts/probar_kimi.py            # manda un mensaje corto y muestra la respuesta
    python scripts/probar_kimi.py --modelos  # lista los modelos que tu cuenta puede usar

Lee SAAP_KIMI_API_KEY, SAAP_KIMI_BASE_URL y SAAP_KIMI_MODEL del archivo .env (o de las
variables de entorno). La API key NUNCA se imprime. No hace falta tener el backend levantado.
"""

import json
import os
import sys
import urllib.error
import urllib.request
from pathlib import Path

# La consola de Windows usa cp1252 por defecto: se fuerza UTF-8 para los acentos.
sys.stdout.reconfigure(encoding="utf-8")

BASE_URL_POR_DEFECTO = "https://api.moonshot.ai/v1"
MODELO_POR_DEFECTO = "kimi-k3"


def leer_env():
    """Variables del .env de la raiz (las del entorno tienen prioridad)."""
    valores = {}
    ruta = Path(__file__).resolve().parent.parent / ".env"
    if ruta.exists():
        for linea in ruta.read_text(encoding="utf-8").splitlines():
            linea = linea.strip()
            if linea and not linea.startswith("#") and "=" in linea:
                clave, valor = linea.split("=", 1)
                valores[clave.strip()] = valor.strip().strip('"').strip("'")
    for clave in ("SAAP_KIMI_API_KEY", "SAAP_KIMI_BASE_URL", "SAAP_KIMI_MODEL"):
        if os.environ.get(clave):
            valores[clave] = os.environ[clave]
    return valores


def pedir(metodo, url, api_key, cuerpo=None):
    datos = json.dumps(cuerpo).encode("utf-8") if cuerpo is not None else None
    req = urllib.request.Request(url, data=datos, method=metodo)
    req.add_header("Authorization", f"Bearer {api_key}")
    req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=60) as respuesta:
            return json.loads(respuesta.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        detalle = error.read().decode("utf-8", errors="replace")
        try:
            detalle = json.loads(detalle)["error"]["message"]
        except (ValueError, KeyError, TypeError):
            pass
        salir(f"La API respondio {error.code}: {detalle}\n{consejo(error.code)}")
    except urllib.error.URLError as error:
        salir(f"No se pudo conectar con {url}: {error.reason}")


def consejo(codigo):
    if codigo == 401:
        return ("Pista: la key es incorrecta, o es de otra region. Las keys de api.moonshot.ai (internacional) "
                "no sirven en api.moonshot.cn (China) y al reves.")
    if codigo in (402, 403, 429):
        return "Pista: puede ser falta de saldo/creditos en la cuenta o un limite de uso. Revisalo en platform.kimi.ai."
    return ""


def salir(mensaje):
    print(f"\n[ERROR] {mensaje}")
    sys.exit(1)


def main():
    env = leer_env()
    api_key = env.get("SAAP_KIMI_API_KEY", "")
    if not api_key:
        salir("Falta SAAP_KIMI_API_KEY. Copiá .env.example a .env y completala (la key se crea en platform.kimi.ai -> API Keys).")
    base_url = (env.get("SAAP_KIMI_BASE_URL") or BASE_URL_POR_DEFECTO).rstrip("/")
    modelo = env.get("SAAP_KIMI_MODEL") or MODELO_POR_DEFECTO

    print(f"Servidor: {base_url}")
    print(f"Key:      cargada ({len(api_key)} caracteres, no se muestra)")

    if "--modelos" in sys.argv:
        respuesta = pedir("GET", f"{base_url}/models", api_key)
        print("\nModelos disponibles para tu cuenta:")
        for m in sorted(item["id"] for item in respuesta.get("data", [])):
            print(f"  - {m}")
        print(f"\nModelo configurado: {modelo}")
        return

    # Mismo tipo de pedido que hace el backend: JSON mode y sin razonamiento.
    cuerpo = {
        "model": modelo,
        "messages": [
            {"role": "system", "content": 'Respondé solo con un objeto JSON: {"intencion": "...", "respuesta": "..."}.'},
            {"role": "user", "content": "Decime hola en una frase corta."},
        ],
        "response_format": {"type": "json_object"},
        "max_completion_tokens": 300 if not modelo.startswith("kimi-k3") else 1200,
    }
    if modelo.startswith("kimi-k2.6"):
        cuerpo["thinking"] = {"type": "disabled"}
    if modelo.startswith("kimi-k3"):
        cuerpo["reasoning_effort"] = "low"

    print(f"Modelo:   {modelo}\n\nEnviando un mensaje de prueba...")
    respuesta = pedir("POST", f"{base_url}/chat/completions", api_key, cuerpo)
    eleccion = respuesta["choices"][0]
    contenido = eleccion["message"].get("content", "")
    print(f"\nRespuesta de Kimi: {contenido}")
    print(f"Motivo de fin: {eleccion.get('finish_reason')}")
    if respuesta.get("usage"):
        print(f"Tokens usados: {respuesta['usage']}")
    try:
        json.loads(contenido)
        print("\n[OK] La conexion funciona y la respuesta es un JSON valido. Ya podés usar el agente con Kimi.")
    except ValueError:
        salir("La conexion funciona, pero la respuesta no es un JSON valido. Probá con otro modelo (--modelos) y avisame.")


if __name__ == "__main__":
    main()
