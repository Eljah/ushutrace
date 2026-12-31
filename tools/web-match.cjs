// Run LocalGame and then node tools/web-match.cjs [room]. If a second
// captain is already playing, REQUIRE_LATE=1 also verifies snapshot delivery.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const room=process.argv[2]||'webcheck-'+Date.now();
const bots=Number(process.env.BOTS||3);
assert(Number.isInteger(bots)&&bots>=1&&bots<=7);
const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function until(test,timeout){
    const end=Date.now()+timeout;
    do {
        if(test())return;
        await delay(150);
    }while(Date.now()<end);
    throw Error('Timed out waiting for '+test);
}
(async()=>{
    const browser=await chromium.launch({headless:true,executablePath:process.env.CHROMIUM_PATH||undefined,
        args:['--disable-dev-shm-usage','--ignore-gpu-blocklist','--enable-webgl','--enable-unsafe-swiftshader',
              '--use-gl=angle','--use-angle=swiftshader','--mute-audio']});
    const page=await browser.newPage({viewport:{width:640,height:360}});
    const errors=[],messages={},commands=new Set(),echo=new Set();
    let slot=-1,serverError=0,initialTick=0,ack=0,boats=0;
    page.on('pageerror',e=>errors.push(e.message));
    page.on('websocket',socket=>{
        socket.on('framesent',({payload:b})=>{
            if(b[1]===1)boats=b[11];
            if(b[1]===5)ack=b.readInt32BE(2);
            if(b[1]===3)commands.add(b[10]);
        });
        socket.on('framereceived',({payload:b})=>{
            const code=b[1];
            messages[code]=(messages[code]||0)+1;
            if(code===6)serverError=b[2];
            if(code===2){
                slot=b[2];
                initialTick=b.readInt32BE(3);
                console.log('Assigned slot',slot,'at tick',initialTick);
            }
            if(code!==4)return;
            let i=6;
            for(let step=0;step<4;step++){
                i++;
                let n=b[i++];
                while(n-->0){
                    const boat=b[i],kind=b[i+5];
                    if(boat===slot)echo.add(kind);
                    i+=7;
                    if(kind===4)i+=3+4*b[i+2];
                }
            }
        });
    });
    const result=()=>({slot,boats,initialTick,ack,messages,serverError,commands:[...commands],echo:[...echo],errors});
    try{
        const url=new URL('http://127.0.0.1:8080/play');
        url.search=new URLSearchParams({room,mode:'jam',bots:String(bots),lang:'ru'});
        await page.goto(url.href,{timeout:45000});
        const link=new URL(await page.locator('#link').inputValue());
        assert.equal(link.searchParams.get('server'),'ws://127.0.0.1:8765/match');
        assert.equal(link.searchParams.get('room'),room);
        assert.equal(link.searchParams.get('bots'),String(bots));
        await page.locator('button[type=submit]').click();
        await until(()=>ack>=initialTick+80||serverError,200000);
        assert.equal(serverError,0);
        assert.equal(boats,bots+1);
        if(process.env.REQUIRE_LATE){
            assert(slot>0&&initialTick>0&&messages[7]>0,'Missing late join');
        }
        for(let n=0;n<14&&(!echo.has(0)||!echo.has(8));n++){
            await page.keyboard.down('w');
            await delay(450);
            await page.keyboard.up('w');
            await page.keyboard.press('x');
            await delay(400);
        }
        await until(()=>echo.has(0)&&echo.has(8),15000);
        await page.keyboard.press('Tab');
        const checkpoint=ack;
        await until(()=>ack>checkpoint,20000);
        if(process.env.MAP_PNG)await page.screenshot({path:process.env.MAP_PNG,timeout:60000});
        assert.deepEqual(errors,[]);
    }finally{
        console.log(result());
        await browser.close();
    }
})().catch(e=>{console.error(e);process.exitCode=1});
