"""End-to-end check of phone-to-phone sync against the real Reco Sync Firebase project.

sync_e2e.py read  CODE   -> prints the messages the emulator sent (decrypted), then deletes them
sync_e2e.py send  CODE   -> sends one test text as if from another phone
sync_e2e.py count CODE   -> prints how many documents are waiting in the link
"""
import base64, hashlib, json, os, sys, time, urllib.request
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
cfg = json.load(open("app/google-services.json"))
PROJECT = cfg["project_info"]["project_id"]
client = next(c for c in cfg["client"] if c["client_info"]["android_client_info"]["package_name"] == "com.haloapps.reco")
KEY = client["api_key"][0]["current_key"]


def secret_from(code):
    s = "".join(ch for ch in code.upper() if ch.isalnum())
    buf = bits = 0
    out = bytearray()
    for ch in s:
        buf = (buf << 5) | ALPHABET.index(ch)
        bits += 5
        if bits >= 8:
            out.append((buf >> (bits - 8)) & 0xFF)
            bits -= 8
    return bytes(out)


def call(url, data=None, token=None, method=None):
    req = urllib.request.Request(url, data=json.dumps(data).encode() if data is not None else None, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    with urllib.request.urlopen(req, timeout=30) as r:
        body = r.read()
        return json.loads(body) if body else {}


def main():
    mode, code = sys.argv[1], sys.argv[2]
    secret = secret_from(code)
    link = hashlib.sha256(b"reco-link:" + secret).hexdigest()[:40]
    aes = AESGCM(hashlib.sha256(b"reco-key:" + secret).digest())
    token = call(f"https://identitytoolkit.googleapis.com/v1/accounts:signUp?key={KEY}", {"returnSecureToken": True})["idToken"]
    base = f"https://firestore.googleapis.com/v1/projects/{PROJECT}/databases/(default)/documents/links/{link}/messages"
    if mode in ("read", "count"):
        docs = call(base, token=token).get("documents", [])
        print("documents waiting:", len(docs))
        if mode == "count":
            return
        for d in docs:
            sealed = base64.b64decode(d["fields"]["c"]["stringValue"])
            plain = json.loads(aes.decrypt(sealed[:12], sealed[12:], None))
            print("RECEIVED FROM EMULATOR:", plain["app"], "|", plain["chat"], "|", plain["text"], "| from", plain["from"])
            call("https://firestore.googleapis.com/v1/" + d["name"], token=token, method="DELETE")
    elif mode == "send":
        payload = {"app": "SMS", "chat": "VM-TESTBK", "sender": "VM-TESTBK", "text": "Your test OTP is 771204",
                   "sentAt": int(time.time() * 1000), "isGroup": False, "outgoing": False, "pkg": None, "from": "India phone"}
        nonce = os.urandom(12)
        sealed = nonce + aes.encrypt(nonce, json.dumps(payload).encode(), None)
        doc_id = hashlib.sha256(os.urandom(16)).hexdigest()[:40]
        call(f"{base}?documentId={doc_id}", {"fields": {
            "d": {"stringValue": "test-runner"},
            "t": {"timestampValue": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())},
            "c": {"stringValue": base64.b64encode(sealed).decode()},
        }}, token=token)
        print("sent test text, doc", doc_id[:8])


main()
