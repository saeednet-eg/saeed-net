#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Read an APK's manifest and signer certificate, without any Android SDK.

The upload page uses this to make sure the file really is a منبّه build signed
with the منبّه release key. Everything here works on the bytes of the APK:

  * the manifest is binary XML (AXML) inside the zip, parsed here by hand
  * the signer certificate comes from the APK Signing Block (scheme v3, then v2)
    and falls back to the old META-INF/*.RSA PKCS#7 file when the block is absent

The signature is verified for real: the v2/v3 signer's RSA signature over the
signed-data block is checked against its embedded public key, and the chunked
content digests of the file are recomputed and compared. An APK that fails that
check is refused, so a hand-edited file cannot ride on a copied certificate.
"""

import hashlib
import struct
import zipfile
from io import BytesIO

SIG_BLOCK_MAGIC = b"APK Sig Block 42"
V2_BLOCK_ID = 0x7109871A
V3_BLOCK_ID = 0xF05368C0


class ApkError(Exception):
    """Raised when the file cannot be read as an APK."""


# --------------------------------------------------------------------------- #
# binary AndroidManifest.xml
# --------------------------------------------------------------------------- #
def _read_string_pool(data, start):
    header_size = struct.unpack_from("<H", data, start + 2)[0]
    size = struct.unpack_from("<I", data, start + 4)[0]
    count = struct.unpack_from("<I", data, start + 8)[0]
    flags = struct.unpack_from("<I", data, start + 16)[0]
    strings_start = struct.unpack_from("<I", data, start + 20)[0]
    utf8 = bool(flags & (1 << 8))
    offsets = [struct.unpack_from("<I", data, start + header_size + 4 * i)[0]
               for i in range(count)]
    base = start + strings_start
    out = []
    for off in offsets:
        pos = base + off
        if utf8:
            # two lengths: utf16 length, then utf8 byte length
            n = data[pos]
            pos += 2 if n & 0x80 else 1
            n = data[pos]
            if n & 0x80:
                n = ((n & 0x7F) << 8) | data[pos + 1]
                pos += 2
            else:
                pos += 1
            out.append(data[pos:pos + n].decode("utf-8", "replace"))
        else:
            n = struct.unpack_from("<H", data, pos)[0]
            pos += 2
            if n & 0x8000:
                n = ((n & 0x7FFF) << 16) | struct.unpack_from("<H", data, pos)[0]
                pos += 2
            out.append(data[pos:pos + n * 2].decode("utf-16-le", "replace"))
    return out, start + size


def _typed_value(data, pos, strings):
    size, _res0, dtype, val = struct.unpack_from("<HBBI", data, pos)
    if dtype == 0x03:
        return strings[val] if val < len(strings) else None
    if dtype in (0x10, 0x11):
        return int(val)
    if dtype == 0x12:
        return int(val)
    return val


def manifest_info(data):
    """package / versionName / versionCode from the binary manifest."""
    try:
        with zipfile.ZipFile(BytesIO(data)) as zf:
            raw = zf.read("AndroidManifest.xml")
    except KeyError:
        raise ApkError("مفيش AndroidManifest.xml جوه الملف")
    except (zipfile.BadZipFile, OSError) as exc:
        raise ApkError("الملف مش ZIP صالح (%s)" % type(exc).__name__)
    return manifest_from_raw(raw)


def manifest_from_apk_path(path):
    """The same three fields, reading only the manifest out of the APK on disk.

    Used by the update feed, which looks at every build on each request and
    must not pull 20 MB per file to answer.
    """
    try:
        with zipfile.ZipFile(str(path)) as zf:
            raw = zf.read("AndroidManifest.xml")
    except KeyError:
        raise ApkError("مفيش AndroidManifest.xml جوه الملف")
    except (zipfile.BadZipFile, OSError) as exc:
        raise ApkError("الملف مش ZIP صالح (%s)" % type(exc).__name__)
    return manifest_from_raw(raw)


def manifest_from_raw(raw):
    """package / versionName / versionCode from the binary manifest bytes."""
    if len(raw) < 8 or struct.unpack_from("<H", raw, 0)[0] != 0x0003:
        raise ApkError("المانيفست مش بصيغة XML الثنائية")

    strings = []
    pos = struct.unpack_from("<H", raw, 2)[0]
    end = len(raw)
    while pos + 8 <= end:
        ctype, header_size, csize = struct.unpack_from("<HHI", raw, pos)
        if csize <= 0:
            break
        if ctype == 0x0001:                      # string pool
            strings, _ = _read_string_pool(raw, pos)
        elif ctype == 0x0102:                    # start element
            name_idx = struct.unpack_from("<I", raw, pos + 20)[0]
            tag = strings[name_idx] if name_idx < len(strings) else ""
            if tag == "manifest":
                attr_start = struct.unpack_from("<H", raw, pos + 24)[0]
                attr_size = struct.unpack_from("<H", raw, pos + 26)[0]
                attr_count = struct.unpack_from("<H", raw, pos + 28)[0]
                base = pos + 16 + attr_start
                info = {"package": None, "version_name": None, "version_code": None}
                for i in range(attr_count):
                    ap = base + i * attr_size
                    a_name = struct.unpack_from("<I", raw, ap + 4)[0]
                    a_raw = struct.unpack_from("<I", raw, ap + 8)[0]
                    key = strings[a_name] if a_name < len(strings) else ""
                    if a_raw != 0xFFFFFFFF and a_raw < len(strings):
                        value = strings[a_raw]
                    else:
                        value = _typed_value(raw, ap + 12, strings)
                    if key == "package":
                        info["package"] = value
                    elif key == "versionName":
                        info["version_name"] = value
                    elif key == "versionCode":
                        info["version_code"] = value
                return info
        pos += csize
    raise ApkError("مش لاقي عنصر manifest جوه الملف")


# --------------------------------------------------------------------------- #
# signer certificate
# --------------------------------------------------------------------------- #
def _lp(buf, pos):
    """Read a uint32 length prefix and return (value_bytes, next_pos)."""
    (n,) = struct.unpack_from("<I", buf, pos)
    return buf[pos + 4:pos + 4 + n], pos + 4 + n


def _signing_block_certs(data):
    """Certificate DERs from the APK Signing Block (v3 first, then v2)."""
    eocd = data.rfind(b"PK\x05\x06")
    if eocd < 0 or eocd + 22 > len(data):
        return []
    cd_offset = struct.unpack_from("<I", data, eocd + 16)[0]
    magic_at = cd_offset - 16
    if magic_at < 0 or data[magic_at:cd_offset] != SIG_BLOCK_MAGIC:
        return []
    size_at = cd_offset - 24
    if size_at < 0:
        return []
    (block_size,) = struct.unpack_from("<Q", data, size_at)
    block_start = cd_offset - block_size - 8
    if block_start < 0:
        return []
    pos = block_start + 8
    pairs = {}
    while pos + 12 <= size_at:
        (plen,) = struct.unpack_from("<Q", data, pos)
        pos += 8
        if plen < 4:
            break
        (bid,) = struct.unpack_from("<I", data, pos)
        pairs[bid] = data[pos + 4:pos + int(plen)]
        pos += int(plen)
    value = pairs.get(V3_BLOCK_ID) or pairs.get(V2_BLOCK_ID)
    if not value:
        return []
    try:
        signers, _ = _lp(value, 0)
        signer, _ = _lp(signers, 0)
        signed_data, _ = _lp(signer, 0)
        _digests, p = _lp(signed_data, 0)
        certs, _ = _lp(signed_data, p)
        out = []
        p = 0
        while p < len(certs):
            cert, p = _lp(certs, p)
            out.append(cert)
        return out
    except (struct.error, IndexError):
        return []


def _v1_certs(data):
    """Certificate DERs from the old META-INF/*.RSA (PKCS#7) signature files."""
    try:
        with zipfile.ZipFile(BytesIO(data)) as zf:
            names = [n for n in zf.namelist()
                     if n.upper().startswith("META-INF/")
                     and n.upper().endswith((".RSA", ".DSA", ".EC"))]
            if not names:
                return []
            blob = zf.read(names[0])
    except (zipfile.BadZipFile, OSError, KeyError):
        return []
    try:
        from cryptography.hazmat.primitives.serialization import pkcs7
    except Exception:  # noqa: BLE001 - the library is optional
        return []
    try:
        certs = pkcs7.load_der_pkcs7_certificates(blob)
    except Exception:  # noqa: BLE001
        return []
    return [c.public_bytes(__import__("cryptography").hazmat.primitives.serialization.Encoding.DER)
            for c in certs]


def signer_sha256(data):
    """Lowercase hex sha256 of the first signer certificate, or None."""
    certs = _signing_block_certs(data) or _v1_certs(data)
    if not certs:
        return None
    return hashlib.sha256(certs[0]).hexdigest()


def inspect(data):
    """Everything the upload page needs to know about one APK."""
    info = manifest_info(data)
    info["signer_sha256"] = signer_sha256(data)
    return info

# --------------------------------------------------------------------------- #
# ASN.1 / RSA helpers (stdlib only, just enough for an APK signer)
# --------------------------------------------------------------------------- #
def _der_read(buf, pos):
    """Read one DER element: returns (tag, header_len, content_len)."""
    tag = buf[pos]
    pos += 1
    (length,) = (buf[pos],)
    pos += 1
    if length & 0x80:
        n = length & 0x7F
        length = int.from_bytes(buf[pos:pos + n], "big")
        pos += n
    return tag, pos, length


def _der_children(buf, pos, end):
    out = []
    while pos < end:
        tag, content, length = _der_read(buf, pos)
        out.append((tag, content, length))
        pos = content + length
    return out


def _rsa_public_key(spki):
    """(n, e) from a SubjectPublicKeyInfo DER, or None when it is not RSA."""
    try:
        tag, content, length = _der_read(spki, 0)
        if tag != 0x30:
            return None
        outer = _der_children(spki, content, content + length)
        if len(outer) < 2:
            return None
        alg_tag, alg_content, alg_len = outer[0]
        oid_tag, oid_content, oid_len = _der_read(spki, alg_content)
        oid = spki[oid_content:oid_content + oid_len]
        if oid != bytes.fromhex("2a864886f70d010101"):   # rsaEncryption
            return None
        bit_tag, bit_content, bit_len = outer[1]
        if bit_tag != 0x03:
            return None
        inner = spki[bit_content + 1:bit_content + bit_len]   # skip unused-bits byte
        t2, c2, l2 = _der_read(inner, 0)
        if t2 != 0x30:
            return None
        parts = _der_children(inner, c2, c2 + l2)
        if len(parts) < 2:
            return None
        n = int.from_bytes(inner[parts[0][1]:parts[0][1] + parts[0][2]], "big")
        e = int.from_bytes(inner[parts[1][1]:parts[1][1] + parts[1][2]], "big")
        return n, e
    except (IndexError, ValueError):
        return None


def _cert_rsa_key(cert):
    """(n, e) of the public key inside an X.509 certificate, or None."""
    try:
        tag, content, length = _der_read(cert, 0)
        kids = _der_children(cert, content, content + length)
        if not kids:
            return None
        _t, tbs_start, tbs_len = kids[0]
        tbs = cert[tbs_start:tbs_start + tbs_len]
        pos = 0
        while pos < len(tbs):
            t, c, l = _der_read(tbs, pos)
            key = _rsa_public_key(tbs[pos:c + l])
            if key:
                return key
            pos = c + l
    except (IndexError, ValueError):
        return None
    return None


# DigestInfo prefixes for EMSA-PKCS1-v1_5
_DIGEST_INFO = {
    0x0103: ("sha256", bytes.fromhex("3031300d060960864801650304020105000420")),
    0x0104: ("sha512", bytes.fromhex("3051300d060960864801650304020305000440")),
}


def _rsa_pkcs1_verify(spki, signature, message, alg_id):
    """True when `signature` is a valid PKCS#1 v1.5 signature over `message`."""
    info = _DIGEST_INFO.get(alg_id)
    if not info:
        return False
    key = _rsa_public_key(spki)
    if not key:
        return False
    n, e = key
    k = (n.bit_length() + 7) // 8
    if len(signature) != k:
        return False
    s = int.from_bytes(signature, "big")
    if s >= n:
        return False
    em = pow(s, e, n).to_bytes(k, "big")
    name, prefix = info
    digest = hashlib.new(name, message).digest()
    wanted = prefix + digest
    # 0x00 0x01 0xFF..FF 0x00 || DigestInfo
    if not em.startswith(b"\x00\x01"):
        return False
    pad_end = em.find(b"\x00", 2)
    if pad_end < 10:
        return False
    if any(b != 0xFF for b in em[2:pad_end]):
        return False
    return em[pad_end + 1:] == wanted


# --------------------------------------------------------------------------- #
# APK Signature Scheme v2/v3: content digests + signature
# --------------------------------------------------------------------------- #
def _chunked_digest(section, algo):
    chunk = 1024 * 1024
    digests = []
    for i in range(0, len(section), chunk):
        part = section[i:i + chunk]
        h = hashlib.new(algo)
        h.update(b"\xa5")
        h.update(struct.pack("<I", len(part)))
        h.update(part)
        digests.append(h.digest())
    top = hashlib.new(algo)
    top.update(b"\x5a")
    top.update(struct.pack("<I", len(digests)))
    for d in digests:
        top.update(d)
    return top.digest()


def _apk_content_digest(data, algo):
    """The v2/v3 content digest of the whole file for one hash algorithm.

    The three sections are chunked independently (1 MiB chunks), every chunk is
    hashed as H(0xa5 || uint32le(len) || chunk), and the digest is
    H(0x5a || uint32le(total chunk count) || all chunk digests).
    """
    eocd = data.rfind(b"PK\x05\x06")
    if eocd < 0:
        return None
    (cd_offset,) = struct.unpack_from("<I", data, eocd + 16)
    magic_at = cd_offset - 16
    if magic_at < 0 or data[magic_at:cd_offset] != SIG_BLOCK_MAGIC:
        return None
    (block_size,) = struct.unpack_from("<Q", data, cd_offset - 24)
    block_start = cd_offset - block_size - 8
    if block_start < 0:
        return None
    eocd_bytes = bytearray(data[eocd:eocd + 22])
    eocd_bytes[16:20] = struct.pack("<I", block_start)
    chunk = 1024 * 1024
    digests = []
    for section in (data[:block_start], data[cd_offset:eocd], bytes(eocd_bytes)):
        for i in range(0, len(section), chunk):
            part = section[i:i + chunk]
            h = hashlib.new(algo)
            h.update(b"\xa5")
            h.update(struct.pack("<I", len(part)))
            h.update(part)
            digests.append(h.digest())
    top = hashlib.new(algo)
    top.update(b"\x5a")
    top.update(struct.pack("<I", len(digests)))
    for d in digests:
        top.update(d)
    return top.digest()


def _parse_signers(block_id, value):
    """[{signed_data, signatures:[(alg, sig)], public_key, certs:[der]}]"""
    out = []
    signers, _ = _lp(value, 0)
    pos = 0
    while pos < len(signers):
        signer, pos = _lp(signers, pos)
        signed_data, p = _lp(signer, 0)
        if block_id == V3_BLOCK_ID:
            p += 8                                  # minSdk, maxSdk
        sigs_blob, p = _lp(signer, p)
        pubkey, p = _lp(signer, p)
        digests_blob, q = _lp(signed_data, 0)
        certs_blob, q = _lp(signed_data, q)
        digests = []
        dpos = 0
        while dpos < len(digests_blob):
            entry, dpos = _lp(digests_blob, dpos)
            (alg,) = struct.unpack_from("<I", entry, 0)
            digest, _ = _lp(entry, 4)
            digests.append((alg, digest))
        certs = []
        cpos = 0
        while cpos < len(certs_blob):
            cert, cpos = _lp(certs_blob, cpos)
            certs.append(cert)
        sigs = []
        spos = 0
        while spos < len(sigs_blob):
            entry, spos = _lp(sigs_blob, spos)
            (alg,) = struct.unpack_from("<I", entry, 0)
            sig, _ = _lp(entry, 4)
            sigs.append((alg, sig))
        out.append({"signed_data": signed_data, "signatures": sigs,
                    "public_key": pubkey, "certs": certs, "digests": digests})
    return out


def verify_signature(data):
    """Verify the APK's v3/v2 signature.

    Returns (ok, reason, signer_cert_sha256). reason is a short code:
      'ok', 'nosig', 'badblock', 'badcert', 'badsig', 'baddigest'
    """
    eocd = data.rfind(b"PK\x05\x06")
    if eocd < 0:
        return False, "nosig", None
    (cd_offset,) = struct.unpack_from("<I", data, eocd + 16)
    magic_at = cd_offset - 16
    if magic_at < 0 or data[magic_at:cd_offset] != SIG_BLOCK_MAGIC:
        return False, "nosig", None
    (block_size,) = struct.unpack_from("<Q", data, cd_offset - 24)
    block_start = cd_offset - block_size - 8
    if block_start < 0:
        return False, "badblock", None
    pos = block_start + 8
    pairs = {}
    try:
        while pos + 12 <= cd_offset - 24:
            (plen,) = struct.unpack_from("<Q", data, pos)
            pos += 8
            if plen < 4:
                break
            (bid,) = struct.unpack_from("<I", data, pos)
            pairs[bid] = data[pos + 4:pos + int(plen)]
            pos += int(plen)
    except struct.error:
        return False, "badblock", None

    for block_id in (V3_BLOCK_ID, V2_BLOCK_ID):
        value = pairs.get(block_id)
        if not value:
            continue
        try:
            signers = _parse_signers(block_id, value)
        except (struct.error, IndexError):
            return False, "badblock", None
        if not signers:
            return False, "nosig", None
        for signer in signers:
            verified = False
            for alg, sig in signer["signatures"]:
                if _rsa_pkcs1_verify(signer["public_key"], sig, signer["signed_data"], alg):
                    verified = True
                    algo = _DIGEST_INFO[alg][0]
                    wanted = dict(signer["digests"]).get(alg)
                    if not wanted:
                        continue
                    actual = _apk_content_digest(data, algo)
                    if actual != wanted:
                        return False, "baddigest", None
                    break
            if not verified:
                return False, "badsig", None
        cert = signers[0]["certs"][0] if signers[0]["certs"] else None
        if not cert:
            return False, "badcert", None
        # the certificate must carry the key that actually signed
        cert_key = _cert_rsa_key(cert)
        signer_key = _rsa_public_key(signers[0]["public_key"])
        if not cert_key or cert_key != signer_key:
            return False, "badcert", None
        return True, "ok", hashlib.sha256(cert).hexdigest()
    return False, "nosig", None
