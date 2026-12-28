import struct,sys
def cmap(p):
    d=open(p,'rb').read(); n=struct.unpack('>H',d[4:6])[0]; t={}
    for i in range(n):
        g,c,o,l=struct.unpack('>4sIII',d[12+16*i:28+16*i]); t[g]=o
    b=t[b'cmap']; k=struct.unpack('>H',d[b+2:b+4])[0]; s=set()
    for i in range(k):
        pl,en,o=struct.unpack('>HHI',d[b+4+8*i:b+12+8*i]); q=b+o; f=struct.unpack('>H',d[q:q+2])[0]
        if pl==1: continue
        if f==4:
            sc=struct.unpack('>H',d[q+6:q+8])[0]//2; R=lambda a:struct.unpack('>%dH'%sc,d[a:a+2*sc])
            e=R(q+14); st=R(q+16+2*sc); dl=R(q+16+4*sc); ro=q+16+6*sc; r=R(ro)
            for x in range(sc):
                for c in range(st[x],min(e[x],0xfffe)+1):
                    if r[x]==0: g=(c+dl[x])&0xffff
                    else:
                        a=ro+2*x+r[x]+2*(c-st[x]); g=struct.unpack('>H',d[a:a+2])[0]
                    if g: s.add(c)
        elif f==12:
            for x in range(struct.unpack('>I',d[q+12:q+16])[0]):
                a,z,_=struct.unpack('>III',d[q+16+12*x:q+28+12*x]); s.update(range(a,z+1))
    return s
if __name__=='__main__':
    A=set()
    for f in ('DroidSans.ttf','DroidSansJapanese.ttf','DroidSansFallback.ttf'):
        s=cmap(f); A|=s
        print(f,len(s),'私用領域',len([c for c in s if 0xe000<=c<0xf900]),'BMP外',len([c for c in s if c>0xffff]))
    pua=sorted(c for c in A if 0xe000<=c<0xf900 or c>0xffff); r=[]
    for c in pua:
        if r and c==r[-1][1]+1: r[-1][1]=c
        else: r.append([c,c])
    print('範囲',[(hex(a),hex(b)) for a,b in r][:40])
    print('記号',''.join(chr(c) for c in sorted(A) if 0x2000<=c<0x2e80 and c not in range(0x2000,0x2010) and c not in range(0x2028,0x2030) and c not in range(0x205f,0x2070)))
    t="´ω`Дд∀・ﾟ▽≧≦＾；＿￣ε⌒ノシヽ∇♥♡☺☹☀☁☂☃❤✿♪♫♬☎✌✨★☆ლಠ益ʕᴥ•ʔσ゜゜ﾉｼ┻━┳╯°□︵╰╮╭┐┌ヾ´｀〃∩⊃⊂ミっづ彡∠Σ"
    print('ない字',[c for c in dict.fromkeys(t) if ord(c) not in A])
