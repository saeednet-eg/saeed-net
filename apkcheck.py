#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Read an APK's manifest and signer certificate, without any Android SDK.

The upload page uses this to make sure the file really is a منبّه build signed
with the منبّه release key. Everything here works on the bytes of the APK:

  * the manifest is binary XML (AXML) inside the zip, parsed here by hand
  * the signer certificate comes from the APK Signing Block (scheme v3, then v2)
    and falls back to the old META-INF/*.RSA PKCS#7 file when the block is absent

Nothing is verified cryptographically; the point is to reject the wrong app or
the wrong signing key, not to replace apksigner.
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
