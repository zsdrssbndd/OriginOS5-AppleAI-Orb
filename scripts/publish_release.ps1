$env:HTTP_PROXY = 'http://127.0.0.1:7890'
$env:HTTPS_PROXY = 'http://127.0.0.1:7890'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

gh release create v1.1.0 `
  "dist\AIOrb-OriginOS5-KSU-Module.zip#AIOrb-OriginOS5-KSU-Module.zip" `
  "dist\AIOrb-LSPosed.apk#AIOrb-LSPosed.apk" `
  --title "v1.1.0 · OriginOS 5 苹果 AI 液态光球唤醒动画模块" `
  --notes-file "$PSScriptRoot\release_notes.md"
