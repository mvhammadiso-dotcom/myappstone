"""Qisqa imzo kalitini (STONE_KALIT) sertifikat yordamida to'liq kalitga aylantiradi.

Ishlatish: kalit.py sertifikat.pem chiqadigan-kalit.pem  (STONE_KALIT muhitdan olinadi)
Kalit RSA tub sonlaridan biri: qolgan hammasi undan va ochiq sertifikatdan hisoblanadi.
"""
import base64, os, re, subprocess, sys

cert, out = sys.argv[1:3]
raw = re.sub(r'\s', '', os.environ['STONE_KALIT'])
try:
    p = int.from_bytes(base64.urlsafe_b64decode(raw + '=' * (-len(raw) % 4)), 'big')
except ValueError:
    p = 0
n = int(subprocess.check_output(['openssl', 'x509', '-in', cert, '-noout', '-modulus'], text=True).split('=')[1], 16)
if p < 3 or p == n or n % p:
    sys.exit(f"::error::STONE_KALIT noto'g'ri yoki to'liq nusxalanmagan (hozir {len(raw)} belgi)")
q, e = n // p, 65537
d = pow(e, -1, (p - 1) * (q - 1))


def tlv(tag, b):
    s = len(b)
    size = bytes([s]) if s < 128 else (lambda x: bytes([128 | len(x)]) + x)(s.to_bytes((s.bit_length() + 7) // 8, 'big'))
    return bytes([tag]) + size + b


der = tlv(0x30, b''.join(tlv(2, v.to_bytes(v.bit_length() // 8 + 1, 'big')) for v in (0, n, e, d, p, q, d % (p - 1), d % (q - 1), pow(q, -1, p))))
b = base64.encodebytes(der).decode()
with os.fdopen(os.open(out, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600), 'w') as f:
    f.write('-----BEGIN RSA PRIVATE' + ' KEY-----\n' + b + '-----END RSA PRIVATE' + ' KEY-----\n')
