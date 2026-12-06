const $ = (id) => document.getElementById(id);
const qs = (selector) => document.querySelector(selector);
const qsa = (selector) => [...document.querySelectorAll(selector)];

const defaultData = {
  patientId: '', patientName: '', birthDate: '', sex: 'female', menopause: 'post', therapy: 'oral_bp',
  egfr: '', tsh: '', recentFracture: 'no', diabetes: 'no', thyroidUnstable: false, ckd: false,
  baselineDate: '', followupDate: '', followupTiming: '3개월', pinpBaseline: '', pinpFollowup: '',
  ctxBaseline: '', ctxFollowup: '', balpBaseline: '', balpFollowup: '', tracpBaseline: '', tracpFollowup: '', targetReached: false,
  selectedOrder: ''
};
let data = {...defaultData};

const fields = Object.keys(defaultData);
function readForm(){ fields.forEach(key => { const node = $(key); if (!node) return; data[key] = node.type === 'checkbox' ? node.checked : node.value; }); }
function writeForm(){ fields.forEach(key => { const node = $(key); if (!node) return; if(node.type === 'checkbox') node.checked = !!data[key]; else node.value = data[key] ?? ''; }); updatePatientBadge(); }
function updatePatientBadge(){ $('sidePatientName').textContent = data.patientName || '새 환자'; $('sidePatientMeta').textContent = data.patientId || '환자정보를 입력하세요'; }
function save(){ readForm(); localStorage.setItem('dexaTxDraft', JSON.stringify(data)); updatePatientBadge(); }
function loadSaved(){ try { const saved = JSON.parse(localStorage.getItem('dexaTxDraft')); if(saved) data = {...defaultData, ...saved}; } catch(e){} writeForm(); }
function loadDicomContext(){
  try {
    const context = JSON.parse(localStorage.getItem('dexaTx.dicomContext') || 'null');
    const patient = context?.patient || {};
    const exam = context?.exam || {};
    if (!patient.name && !patient.patientId) return;
    data.patientName = patient.name || data.patientName;
    data.patientId = patient.patientId || data.patientId;
    const sex = patient.sex || '';
    const age = Number.isFinite(Number(patient.ageYears)) ? `${Number(patient.ageYears).toFixed(1)}세` : '';
    data.birthDate = [sex, age].filter(Boolean).join(' / ') || data.birthDate;
    if (patient.sex) {
      const normalizedSex = String(patient.sex).toLowerCase();
      data.sex = normalizedSex.startsWith('m') || normalizedSex.includes('남') ? 'male' : 'female';
    }
    if (patient.postmenopausal === true) data.menopause = 'post';
    if (patient.postmenopausal === false) data.menopause = 'pre';
    data.dicomSource = exam.fileName || 'DICOM';
    $('patientId').readOnly = true;
    $('patientName').readOnly = true;
    $('birthDate').readOnly = true;
    localStorage.removeItem('dexaTx.dicomContext');
  } catch (e) {
    console.warn('DICOM context could not be loaded:', e);
  }
}
function showPanel(id){ qsa('.panel').forEach(p => p.classList.toggle('active', p.id === id)); qsa('.step').forEach(s => s.classList.toggle('active', s.dataset.target === id)); if(id==='markers') renderRecommendation(); if(id==='assessment') renderAssessment(); if(id==='record') renderRecord(); window.scrollTo({top:0,behavior:'smooth'}); }

function number(id){ const value = parseFloat($(id)?.value); return Number.isFinite(value) ? value : null; }
function change(base, follow){ return base !== null && follow !== null && base !== 0 ? ((follow-base)/base)*100 : null; }
function fmtChange(value){ return value === null ? '—' : `${value > 0 ? '+' : ''}${value.toFixed(1)}%`; }

function renderWarnings(){
  readForm(); const warnings=[];
  if(data.egfr && Number(data.egfr)<30) warnings.push('eGFR 30 미만입니다. 진행된 CKD 표지자(BALP + TRACP5b)와 기관 기준을 확인하세요.');
  if(data.thyroidUnstable) warnings.push('갑상선 기능 또는 LT4 용량이 변화 중입니다. 안정 후 기저치를 새로 설정하는 것을 고려하세요.');
  if(data.recentFracture==='yes') warnings.push('최근 골절은 6개월~1년까지 BTM을 상승시킬 수 있어 기저치 해석에 주의가 필요합니다.');
  $('checkWarnings').innerHTML = warnings.length ? warnings.map(x=>`<div class="warning">⚠ ${x}</div>`).join('') : '<div class="warning" style="background:#ecfaf4;border-color:#c6eadb;color:#187e60">✓ 현재 입력된 임상 상황에서 주요 주의사항이 없습니다. 검사 조건을 기관 기준으로 확인하세요.</div>';
}
function renderRecommendation(){
  readForm(); const ckd = (data.egfr && Number(data.egfr)<30) || data.ckd==='true' || data.ckd===true;
  const standard = ckd ? 'BALP + TRACP5b' : 'tPINP + β-CTX-I';
  $('markerRecommendation').innerHTML = `<strong>추천 표지자: ${standard}</strong><p>${ckd ? '진행된 CKD 가능성이 있어 β-CTX-I와 tPINP의 축적 영향을 피하는 CKD용 표지자를 우선 제안합니다.' : '정상 또는 경도 신기능 저하에서는 골형성·골흡수 표지자를 함께 측정합니다.'} 기관의 eGFR 기준과 PINP(total/intact) 검사법을 확인하세요.</p>`;
}
function renderChanges(){
  readForm(); const rows=[['pinp',19.9,24.8],['ctx',30.8,44.5],['balp',19.6,24.3],['tracp',26.2,26.2]];
  rows.forEach(([key])=>{ const value=change(number(`${key}Baseline`),number(`${key}Followup`)); $(`${key}Change`).textContent=fmtChange(value); $(`${key}Change`).className = value===null?'':(value<0?'good':'up'); });
}
function calculate(){
  readForm(); renderChanges(); const results=[];
  const therapy=data.therapy; const pinp=change(number('pinpBaseline'),number('pinpFollowup')); const ctx=change(number('ctxBaseline'),number('ctxFollowup')); const balp=change(number('balpBaseline'),number('balpFollowup')); const tracp=change(number('tracpBaseline'),number('tracpFollowup'));
  if(therapy==='anabolic') { if(pinp!==null && pinp>=24.8) results.push('PINP가 24.8% 이상 증가하여 골형성제의 기대 반응 기준을 충족합니다.'); }
  else if(therapy==='denosumab') { if(ctx!==null && ctx<=-30.8) results.push('β-CTX가 의미 있게 감소했습니다. 데노수맙 주사 일정과 함께 확인하세요.'); }
  else if((pinp!==null && pinp<=-19.9)||(ctx!==null && ctx<=-30.8)) results.push('PINP 또는 β-CTX가 RCV 이상 감소했습니다. 치료 반응 가능성이 있습니다.');
  if(data.targetReached==='true'||data.targetReached===true) results.push('폐경 전 여성 참고범위 중앙값 이하 도달을 의사가 확인했습니다.');
  if(!results.length && ((balp!==null&&Math.abs(balp)>=19.6)||(tracp!==null&&Math.abs(tracp)>=26.2))) results.push('CKD 대체 표지자에서 의미 있는 변화가 관찰되었습니다. 방향과 기관 기준을 확인하세요.');
  const box=$('calculationResult'); box.innerHTML=results.length ? `<div class="result">✓ ${results.join('<br>✓ ')}</div>` : '<div class="result caution">아직 명확한 RCV 반응이 계산되지 않았습니다. 검사 조건, 순응도, 복용법 및 이차성 원인을 순서대로 확인하세요.</div>';
  renderAssessment(); renderRecord(); save();
}
function renderAssessment(){
  readForm(); const alerts=[]; const ckd=(data.egfr&&Number(data.egfr)<30)||data.ckd==='true'||data.ckd===true;
  if(ckd) alerts.push(['yellow','CKD 경고: β-CTX-I와 tPINP 상승만으로 고회전성 골질환으로 판단하지 말고 BALP·TRACP5b·PTH와 함께 추세를 확인하세요.']);
  if(data.diabetes==='yes') alerts.push(['blue','당뇨병: 낮은 BTM은 낮은 골절 위험을 의미하지 않습니다. 낮은 BTM이면 PTH를 함께 확인하세요.']);
  if(data.thyroidUnstable) alerts.push(['red','갑상선 경고: 기능이 안정되기 전 BTM을 약제 반응으로 해석하지 마세요.']);
  $('clinicalAlerts').innerHTML=alerts.length?alerts.map(([c,t])=>`<div class="alert ${c}">⚠ ${t}</div>`).join(''):'<div class="alert blue">현재 입력된 특수 상황 경고가 없습니다. 최종 판단 전 BMD·FRAX·골절력을 함께 확인하세요.</div>';
  const names={oral_bp:'경구 비스포스포네이트',zoledronic:'졸레드론산',denosumab:'데노수맙',anabolic:'테리파라타이드·아발로파라타이드',romosozumab:'로모소주맙',none:'치료 전'};
  $('therapyAssessment').innerHTML=`현재 치료: <strong>${names[data.therapy]}</strong><br><br>${therapyText(data.therapy)}`;
  if(ckd){$('referralTitle').textContent='신장내과 협진 기준을 확인하세요.';$('referralBody').textContent='eGFR 대략 30 미만 또는 투석 환자에서 골흡수억제제를 고려하거나 저회전 골질환이 의심되면 협진을 검토합니다.';} else if(data.thyroidUnstable){$('referralTitle').textContent='내분비내과 협진을 고려하세요.';$('referralBody').textContent='갑상선 기능 변화와 BTM 해석이 겹치는 경우 기능 안정화 후 재평가가 필요합니다.';} else {$('referralTitle').textContent='현재 입력값을 바탕으로 협진 필요성을 확인합니다.';$('referralBody').textContent='무반응 원인을 모두 확인했는데도 반응이 없거나 이차성 원인이 의심되면 전문과 협진을 검토합니다.';}
  renderTrend();
}
function therapyText(t){ const texts={oral_bp:'3개월 후 PINP 38% 초과 또는 β-CTX 56% 초과 감소(참고: IOF/ECTS 2017), 또는 2025 RCV 기준을 확인합니다.',zoledronic:'3–6개월 기관 기준으로 PINP·β-CTX의 RCV 이상 감소 또는 목표 참고범위 도달을 확인합니다.',denosumab:'β-CTX의 강한 억제가 기대됩니다. 억제되지 않으면 주사 일정과 검사 조건을 확인합니다.',anabolic:'PINP 24.8% 이상 증가를 참고합니다. 기저 PINP가 낮은 당뇨병 환자는 상대적 증가를 함께 봅니다.',romosozumab:'초기 PINP 증가와 β-CTX 감소의 이중 작용을 함께 평가합니다. 기관별 기준을 확인합니다.',none:'치료 전 기저치로 PINP + β-CTX-I 측정을 우선 고려합니다.'}; return texts[t]||texts.none; }
function renderTrend(){
  const values=[['PINP',number('pinpBaseline'),number('pinpFollowup'),'#2f6fed'],['β-CTX',number('ctxBaseline'),number('ctxFollowup'),'#16a477'],['BALP',number('balpBaseline'),number('balpFollowup'),'#df9b21']].filter(x=>x[1]!==null||x[2]!==null); const chart=$('trendChart'); if(!values.length){chart.innerHTML='<div class="chart-empty">결과값을 입력하면 추세가 표시됩니다.</div>';return;} const all=values.flatMap(v=>v.slice(1,3)).filter(Number.isFinite); const min=Math.min(...all),max=Math.max(...all),range=max-min||1; const y=v=>145-((v-min)/range)*115; const x1=130,x2=350; let svg=`<svg class="line-svg" viewBox="0 0 480 170" preserveAspectRatio="none"><line x1="40" y1="145" x2="450" y2="145" stroke="#cbd5e2"/><text x="45" y="163" fill="#9aa6b5" font-size="10">기저치</text><text x="365" y="163" fill="#9aa6b5" font-size="10">추적</text>`; values.forEach(([name,b,f,color],i)=>{const points=[];if(b!==null)points.push(`${x1},${y(b)}`);if(f!==null)points.push(`${x2},${y(f)}`);svg+=`<polyline points="${points.join(' ')}" fill="none" stroke="${color}" stroke-width="3"/>`;if(b!==null)svg+=`<circle cx="${x1}" cy="${y(b)}" r="4" fill="${color}"/>`;if(f!==null)svg+=`<circle cx="${x2}" cy="${y(f)}" r="4" fill="${color}"/>`;svg+=`<text x="${70+i*105}" y="16" fill="${color}" font-size="10">● ${name}</text>`;}); chart.innerHTML=svg+'</svg>'; }
function renderRecord(){
  readForm(); const names={oral_bp:'경구 비스포스포네이트',zoledronic:'졸레드론산',denosumab:'데노수맙',anabolic:'테리파라타이드·아발로파라타이드',romosozumab:'로모소주맙',none:'치료 전'}; const pinp=change(number('pinpBaseline'),number('pinpFollowup')); const ctx=change(number('ctxBaseline'),number('ctxFollowup')); const marker=((data.egfr&&Number(data.egfr)<30)||data.ckd==='true'||data.ckd===true)?'BALP + TRACP5b':'PINP + β-CTX-I'; $('recordPreview').innerHTML=`<h3>BTM 외래 진료기록 초안</h3><div class="record-row"><strong>환자</strong><span>${data.patientName||'미입력'} (${data.patientId||'환자번호 미입력'})</span></div><div class="record-row"><strong>임상 상황</strong><span>치료: ${names[data.therapy]} · eGFR: ${data.egfr||'미입력'} · 당뇨병: ${data.diabetes==='yes'?'있음':'없음'}</span></div><div class="record-row"><strong>추천 표지자</strong><span>${marker}</span></div><div class="record-row"><strong>결과 비교</strong><span>PINP 변화율: ${fmtChange(pinp)} · β-CTX 변화율: ${fmtChange(ctx)}</span></div><div class="record-row"><strong>참고 판정</strong><span>${data.targetReached==='true'||data.targetReached===true?'목표 참고범위 도달을 의사가 확인함. ':' '}RCV/LSC 기준과 검사 조건을 함께 확인하여 최종 판단 필요.</span></div><div class="record-row"><strong>주의사항</strong><span>본 기록은 진료 보조 초안이며 담당 의사의 확인 후 사용합니다.</span></div>`; }

qsa('.step,.next,.prev').forEach(btn=>btn.addEventListener('click',()=>showPanel(btn.dataset.target||btn.dataset.next||btn.dataset.prev)));
qsa('input,select').forEach(el=>el.addEventListener('input',()=>{save();updatePatientBadge();renderWarnings();renderRecommendation();renderAssessment();renderRecord();}));
qsa('[data-check]').forEach(el=>el.addEventListener('change',renderWarnings));
qsa('[data-order]').forEach(btn=>btn.addEventListener('click',()=>{data.selectedOrder=btn.dataset.order; $('selectedOrder').textContent=`✓ ${btn.dataset.order.toUpperCase()} 오더 세트를 선택했습니다.`;save();}));
$('calculate').addEventListener('click',calculate); $('printRecord').addEventListener('click',()=>window.print());
const treatmentOptionsModal = $('treatmentOptionsModal');
const treatmentOptionsContent = $('treatmentOptionsContent');
let treatmentOptionsCache = '';

function closeTreatmentOptions(){ treatmentOptionsModal.hidden = true; }

function escapeHtml(str) {
  return str.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function formatInline(str) {
  let s = escapeHtml(str);
  s = s.replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>');
  s = s.replace(/\*(.+?)\*/g, '<em>$1</em>');
  s = s.replace(/`(.+?)`/g, '<code style="background:#edf2f7; padding:2px 5px; border-radius:4px; font-family:monospace; font-size:12px;">$1</code>');
  s = s.replace(/&lt;br\s*\/?&gt;/gi, '<br/>');
  return s;
}

function renderMarkdown(md) {
  const lines = md.split('\n');
  let html = '';
  let inTable = false;
  let inList = false;

  for (let i = 0; i < lines.length; i++) {
    let line = lines[i].trim();
    if (!line) {
      if (inTable) { html += '</tbody></table></div>'; inTable = false; }
      if (inList) { html += '</ul>'; inList = false; }
      continue;
    }

    if (line === '---' || line === '***') {
      if (inTable) { html += '</tbody></table></div>'; inTable = false; }
      if (inList) { html += '</ul>'; inList = false; }
      html += '<hr style="margin:16px 0; border:none; border-top:1px solid #e2e8f0;"/>';
      continue;
    }

    if (line.startsWith('# ')) {
      html += `<h1 style="font-size:20px; margin:16px 0 8px; color:#1a202c; letter-spacing:-0.02em;">${escapeHtml(line.slice(2))}</h1>`;
      continue;
    }
    if (line.startsWith('## ')) {
      html += `<h2 style="font-size:16px; margin:18px 0 8px; color:#2b6cb0; border-bottom:1px solid #edf2f7; padding-bottom:5px;">${escapeHtml(line.slice(3))}</h2>`;
      continue;
    }
    if (line.startsWith('### ')) {
      html += `<h3 style="font-size:14px; margin:14px 0 6px; color:#2d3748;">${escapeHtml(line.slice(4))}</h3>`;
      continue;
    }

    if (line.startsWith('> ')) {
      html += `<blockquote style="margin:10px 0; padding:10px 14px; background:#f7fafc; border-left:4px solid #4299e1; border-radius:4px; font-size:13px; color:#4a5568;">${formatInline(line.slice(2))}</blockquote>`;
      continue;
    }

    if (line.startsWith('- ') || line.startsWith('• ')) {
      if (!inList) { html += '<ul style="padding-left:22px; margin:8px 0; font-size:13px; line-height:1.65;">'; inList = true; }
      let item = line.replace(/^[-•] /, '');
      let check = '';
      if (item.startsWith('[ ] ')) { check = '<span style="color:#718096; font-size:14px;">☐ </span>'; item = item.slice(4); }
      else if (item.startsWith('[x] ')) { check = '<span style="color:#3182ce; font-size:14px;">☑ </span>'; item = item.slice(4); }
      html += `<li style="margin-bottom:5px;">${check}${formatInline(item)}</li>`;
      continue;
    } else if (inList) {
      html += '</ul>';
      inList = false;
    }

    if (line.startsWith('|') && line.endsWith('|')) {
      const cells = line.slice(1, -1).split('|').map(c => c.trim());
      if (cells.every(c => /^:?-+:?$/.test(c))) {
        continue;
      }
      if (!inTable) {
        inTable = true;
        html += '<div style="overflow-x:auto; margin:12px 0;"><table style="width:100%; border-collapse:collapse; font-size:12.5px; text-align:left;">';
        html += '<thead style="background:#edf2f7;"><tr>';
        cells.forEach(c => html += `<th style="padding:8px 10px; border:1px solid #cbd5e0; font-weight:600; color:#2d3748;">${formatInline(c)}</th>`);
        html += '</tr></thead><tbody>';
      } else {
        html += '<tr>';
        cells.forEach(c => html += `<td style="padding:7px 10px; border:1px solid #e2e8f0; vertical-align:top; color:#4a5568;">${formatInline(c)}</td>`);
        html += '</tr>';
      }
      continue;
    } else if (inTable) {
      html += '</tbody></table></div>';
      inTable = false;
    }

    html += `<p style="margin:6px 0; font-size:13px; line-height:1.65; color:#2d3748;">${formatInline(line)}</p>`;
  }

  if (inTable) html += '</tbody></table></div>';
  if (inList) html += '</ul>';
  return html;
}

async function openTreatmentOptions(){
  treatmentOptionsModal.hidden = false;
  $('treatmentOptionsTitle').textContent = '골다공증의 치료 옵션 요약';
  if (!treatmentOptionsCache) {
    try {
      treatmentOptionsContent.innerHTML = '<div style="text-align:center; padding:30px; color:#718096;">치료 옵션 요약을 불러오는 중입니다...</div>';
      const res = await fetch('osteoporosis-treatment-options.md');
      if (!res.ok) throw new Error('HTTP ' + res.status);
      const md = await res.text();
      treatmentOptionsCache = renderMarkdown(md);
      treatmentOptionsContent.innerHTML = treatmentOptionsCache;
    } catch (err) {
      console.error(err);
      treatmentOptionsContent.innerHTML = `<div style="padding:20px; color:#e53e3e;">문서를 불러오지 못했습니다. 상단의 [📥 DOCX 원본 다운로드] 버튼을 이용해 주세요.</div>`;
    }
  } else {
    treatmentOptionsContent.innerHTML = treatmentOptionsCache;
  }
}

let indicationsCache = '';
async function openIndicationsModal(e) {
  if (e) e.preventDefault();
  treatmentOptionsModal.hidden = false;
  $('treatmentOptionsTitle').textContent = '골밀도검사(DXA) 적응증 — 체크리스트';
  if (!indicationsCache) {
    try {
      treatmentOptionsContent.innerHTML = '<div style="text-align:center; padding:30px; color:#718096;">DXA 적응증 체크리스트를 불러오는 중입니다...</div>';
      const res = await fetch('dxa-indications-checklist.md');
      if (!res.ok) throw new Error('HTTP ' + res.status);
      const md = await res.text();
      indicationsCache = renderMarkdown(md);
      treatmentOptionsContent.innerHTML = indicationsCache;
    } catch (err) {
      console.error(err);
      treatmentOptionsContent.innerHTML = `<div style="padding:20px; color:#e53e3e;">문서를 불러오지 못했습니다 (${err.message}).</div>`;
    }
  } else {
    treatmentOptionsContent.innerHTML = indicationsCache;
  }
}

$('openTreatmentOptions').addEventListener('click', openTreatmentOptions);
if ($('openIndicationsBtn')) $('openIndicationsBtn').addEventListener('click', openIndicationsModal);
if ($('btnOpenIndicationsLink')) $('btnOpenIndicationsLink').addEventListener('click', openIndicationsModal);
$('closeTreatmentOptions').addEventListener('click', closeTreatmentOptions);
treatmentOptionsModal.addEventListener('click', (event)=>{ if(event.target === treatmentOptionsModal) closeTreatmentOptions(); });
$('loadDemo').addEventListener('click',()=>{data={...defaultData,patientId:'DEXA-2026-001',patientName:'홍길동',birthDate:'1960-04-18',sex:'female',menopause:'post',therapy:'oral_bp',egfr:'68',tsh:'1.8',recentFracture:'no',diabetes:'yes',thyroidUnstable:false,ckd:false,baselineDate:'2026-01-12',followupDate:'2026-04-13',pinpBaseline:'62',pinpFollowup:'45',ctxBaseline:'0.48',ctxFollowup:'0.25',balpBaseline:'',balpFollowup:'',tracpBaseline:'',tracpFollowup:'',targetReached:false};writeForm();renderWarnings();renderRecommendation();renderAssessment();renderRecord();save();showPanel('patient');});
loadSaved();loadDicomContext();writeForm();renderWarnings();renderRecommendation();renderAssessment();renderRecord();save();
