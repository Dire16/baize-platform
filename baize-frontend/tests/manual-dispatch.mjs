// Run against a disposable, seeded database with demo switching on and LLM off.
import {strict as assert} from 'node:assert'
import {createRequire} from 'node:module'
import {preview} from 'vite'
const {chromium}=createRequire(import.meta.url)('playwright')
const env=process.env
const backend=env.BAIZE_TEST_BACKEND
assert.equal(env.BAIZE_ISOLATED_TEST, 'true', 'This test resets demo incidents. Use a disposable database.')
assert.match(backend||'', /^http:\/\/127\.0\.0\.1:\d+$/, 'Set BAIZE_TEST_BACKEND to the isolated backend on loopback')
const port=Number(env.BAIZE_TEST_WEB_PORT||15173)
const base='http://127.0.0.1:'+port
const web=await preview({preview:{host:'127.0.0.1',port,strictPort:true,proxy:{'/api':{target:backend,changeOrigin:true}}}})
let browser
try {
  browser=await chromium.launch({channel:env.BAIZE_BROWSER||'chrome',headless:true})
  const page=await browser.newPage({viewport:{width:1360,height:880}})
  page.setDefaultTimeout(12000)
  const errors=[]
  page.on('pageerror',e=>errors.push(e.message))
  const login=await page.request.post(base+'/api/auth/switch-role',{data:{userCode:'EMP_ZHANG'}})
  assert.equal(login.status(),200)
  const token=(await login.json()).data.token
  await page.goto(base+'/login')
  await page.evaluate(value=>localStorage.setItem('baize_jwt_token',value),token)
  await page.goto(base+'/workspace')
  const pick=async title=>{
    console.log('switch',title,page.url())
    await page.getByRole('button',{name:'演示',exact:true}).click()
    await page.getByRole('menuitem').filter({hasText:title}).first().click()
  }
  const button=(inView,name)=>inView.getByRole('button',{name,exact:true})
  async function openRound(){
    page.once('dialog',dialog=>dialog.accept())
    const response=page.waitForResponse(r=>r.url().includes('/workspace/demo/incident')&&r.request().method()==='POST')
    await pick('公交派单')
    const code=(await (await response).json()).data.instanceCode
    const manual=page.locator('.lane').getByRole('link',{name:'人工派单'})
    await manual.last().click()
    return code
  }
  const dialog=page.locator('dialog[open]').first()
  async function dispatch(estimate){
    const code=await openRound()
    const plan=dialog.getByRole('button',{name:/方案 A/})
    await plan.click()
    await dialog.locator('select').filter({hasText:'请选择待命车辆'}).selectOption({index:1})
    await dialog.locator('select').filter({hasText:'选择同站维修员'}).selectOption('EMP_LI')
    await dialog.locator('select').filter({hasText:'选择优先级'}).selectOption('URGENT')
    if(estimate)await dialog.locator('input[type=datetime-local]').fill('2030-01-01T12:00')
    await button(dialog,'确认派单').click()
    await dialog.getByText(/人工派单给 李师傅/).first().waitFor()
    await button(dialog,'关闭').first().click()
    return code
  }
  async function rowFor(code){
    await page.goto(base+'/events')
    await page.getByRole('searchbox').fill(code)
    const row=page.locator('tbody tr').filter({hasText:'演示'})
    await row.first().waitFor()
    assert.equal(await row.count(),1)
    return row
  }
  const code=await dispatch(false)
  console.log('First dispatch OK')
  await pick('王主管')
  await page.waitForURL('**/audit')
  console.log('supervisor ready')
  const monitored=await rowFor(code)
  assert.equal(await button(monitored,'人工派单').count(),0)
  await button(monitored,'发起督办').click()
  await dialog.locator('textarea').fill('本轮演练请反馈进度')
  await button(dialog,'确认督办').click()
  await dialog.waitFor({state:'hidden'})
  await pick('李师傅')
  await page.waitForURL('**/workspace')
  await button(page,'我的待办').first().click()
  await page.locator('.lane').getByText(/待补恢复时间/).first().waitFor()
  console.log('Mechanic inbox ready')
  const order=await rowFor(code)
  assert.match(await order.innerText(),/待补恢复时间/)
  await button(order,'回填进度').click()
  await dialog.locator('textarea').fill('演练中，已接手')
  await button(dialog,'确认回填').click()
  await dialog.waitFor({state:'hidden'})
  await order.getByText('办理中',{exact:true}).first().waitFor()
  assert.match(await order.innerText(),/待补恢复时间/)
  await button(order,'回填进度').click()
  await dialog.locator('textarea').fill('演练记录已核对')
  await dialog.getByLabel('完成维修并关闭工单').check()
  await dialog.locator('input[type=datetime-local]').fill('2030-01-01T12:00')
  await dialog.locator('input[type=number]').first().fill('0')
  await dialog.locator('input[type=number]').last().fill('800')
  await button(dialog,'确认回填').click()
  await dialog.waitFor({state:'hidden'})
  await order.waitFor({state:'hidden'})
  console.log('closed')
  const second=await dispatch(true)
  assert.notEqual(second,code)
  await pick('李师傅')
  await page.waitForURL('**/workspace')
  const next=await rowFor(second)
  assert.doesNotMatch(await next.innerText(),/待补恢复时间/)
  await button(next,'回填进度').waitFor()
  assert.deepEqual(errors,[])
  console.log('PASS',browser.version(),'1360x880','manual dispatch, supervision, closure, release and second handover branch')
} catch(e) {
  console.error(e)
  process.exitCode=1
} finally {
  await browser?.close()
  await web.close()
}
