import hashlib, struct, zipfile, pathlib, io
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding
P=pathlib.Path(__file__).parent
U=P/'KMP-1.3.62-CALL-FIX-UNSIGNED.apk'
O=P/'KMP-1.3.63-CALL-FIX-T.apk'
KEY=P/'signing/KMP-TEST-private.pem'
CERT=P/'signing/KMP-TEST-cert.pem'
def p32(i):return struct.pack('<I',i)
def p64(i):return struct.pack('<Q',i)
def lp(b):return p32(len(b))+b
def digest(sections):
    chunks=[]
    for s in sections:
        for i in range(0,len(s),1024*1024):
            q=s[i:i+1024*1024]
            chunks.append(hashlib.sha256(b'\xa5'+p32(len(q))+q).digest())
    return hashlib.sha256(b'\x5a'+p32(len(chunks))+b''.join(chunks)).digest()
def eocd(data):
    pos=data.rfind(b'PK\x05\x06')
    assert pos>=0 and pos+22+struct.unpack_from('<H',data,pos+20)[0]==len(data)
    return pos,struct.unpack_from('<I',data,pos+16)[0]
# Preserve all APK entries other than version attributes in binary manifest.
buf=io.BytesIO()
with zipfile.ZipFile(U) as src,zipfile.ZipFile(buf,'w') as dst:
    for inf in src.infolist():
        d=src.read(inf.filename)
        if inf.filename=='AndroidManifest.xml':
            d=bytearray(d)
            old='1.3.62-MEDIA-HOLD'.encode('utf-16le')
            new='1.3.63-CALL-FIX-T'.encode('utf-16le')
            assert len(old)==len(new) and d.count(old)==1
            d=d.replace(old,new)
            assert struct.unpack_from('<I',d,0x1090)[0]==1362
            struct.pack_into('<I',d,0x1090,1363)
            d=bytes(d)
        dst.writestr(inf,d)
data=buf.getvalue()
e,c=eocd(data)
before,central,end=data[:c],data[c:e],data[e:]
key=serialization.load_pem_private_key(KEY.read_bytes(),password=None)
cert=x509.load_pem_x509_certificate(CERT.read_bytes())
pub=key.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
certder=cert.public_bytes(serialization.Encoding.DER)
alg=0x0103 # RSA PKCS#1 v1.5 SHA-256
dg=digest((before,central,end))
signed=lp(lp(p32(alg)+lp(dg)))+lp(lp(certder))+lp(b'')
signature=key.sign(signed,padding.PKCS1v15(),hashes.SHA256())
signer=lp(signed)+lp(lp(p32(alg)+lp(signature)))+lp(pub)
value=lp(lp(signer))
pair=p64(4+len(value))+p32(0x7109871a)+value
size=len(pair)+24
block=p64(size)+pair+p64(size)+b'APK Sig Block 42'
newend=bytearray(end);struct.pack_into('<I',newend,16,c+len(block))
result=before+block+central+newend
O.write_bytes(result)
# Reparse final APK, validate block boundaries, digest and actual RSA signature.
re,rc=eocd(result)
assert result[rc-16:rc]==b'APK Sig Block 42'
sz=struct.unpack_from('<Q',result,rc-24)[0]; start=rc-sz-8
assert struct.unpack_from('<Q',result,start)[0]==sz
assert struct.unpack_from('<I',result,start+16)[0]==0x7109871a
def take(b,o=0):
    n=struct.unpack_from('<I',b,o)[0];assert o+4+n<=len(b)
    return b[o+4:o+4+n],o+4+n
val=result[start+20:rc-24]
signers,off=take(val);assert off==len(val)
one,off=take(signers);assert off==len(signers)
sd,off=take(one)
sigs,off=take(one,off)
pk,off=take(one,off);assert off==len(one)
sigrec,off=take(sigs);assert off==len(sigs) and struct.unpack_from('<I',sigrec)[0]==alg
sig,off=take(sigrec,4);assert off==len(sigrec)
digests,off=take(sd)
certs,off=take(sd,off)
attrs,off=take(sd,off);assert off==len(sd) and not attrs
dg_rec,off=take(digests);assert off==len(digests) and struct.unpack_from('<I',dg_rec)[0]==alg
stored,off=take(dg_rec,4);assert off==len(dg_rec)
encoded,off=take(certs);assert off==len(certs)
parsed=x509.load_der_x509_certificate(encoded)
assert parsed.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)==pk
parsed.public_key().verify(sig,sd,padding.PKCS1v15(),hashes.SHA256())
re_end=bytearray(result[re:]);struct.pack_into('<I',re_end,16,start)
assert stored==digest((result[:start],result[rc:re],re_end))
with zipfile.ZipFile(O) as z,zipfile.ZipFile(U) as s:
    assert z.testzip() is None
    assert z.namelist()==s.namelist()
    assert all(z.read(n)==s.read(n) for n in z.namelist() if n!='AndroidManifest.xml')
print('APK v2 block verified, content digest and RSA signature valid; ZIP verified.')
print('SHA256',hashlib.sha256(result).hexdigest())
