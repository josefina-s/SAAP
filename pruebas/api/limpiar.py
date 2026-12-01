"""Borra los datos temporales de las pruebas (usuarios @saap.test, con su material y archivos).

Uso:  python pruebas/api/limpiar.py          # solo los de los casos de la API (casos...@saap.test)
      python pruebas/api/limpiar.py --todos  # todos los @saap.test, también los de las pruebas de navegador
El ejecutor de casos y el ensayo de la demo crean usuarios casos...@saap.test; el ejecutor los borra solo
al terminar. Las suites de navegador (estudio, pausa, material...) registran usuarios con otros nombres
@saap.test y no se borran solas: para eso es --todos. Nunca toca al usuario de demostración ni a ningún
usuario con otro dominio de correo.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from cliente import Contexto  # noqa: E402

todos = "--todos" in sys.argv
print(f"Se borraron {Contexto().limpiar(todos=todos)} usuarios temporales" + (" (todos los @saap.test)." if todos else " (casos...@saap.test)."))
