param([string]$BaseUrl = 'http://localhost:18080')
$ErrorActionPreference = 'Stop'

function Connect-DemoUser([string]$Username) {
    $session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
    $csrf = Invoke-RestMethod "$BaseUrl/api/v1/auth/csrf" -WebSession $session
    $null = Invoke-RestMethod "$BaseUrl/api/v1/auth/login" -Method Post -WebSession $session -Headers @{ $csrf.headerName = $csrf.token } -ContentType 'application/x-www-form-urlencoded' -Body @{ username = $Username; password = 'DemoPass123!' }
    $csrf = Invoke-RestMethod "$BaseUrl/api/v1/auth/csrf" -WebSession $session
    return @{ Session = $session; Headers = @{ $csrf.headerName = $csrf.token } }
}

function Send-ClaimAction($Connection, [string]$ClaimId, [string]$Action, [long]$Version, $Body) {
    $headers = @{} + $Connection.Headers
    $headers['If-Match'] = '"' + $Version + '"'
    $headers['Idempotency-Key'] = [guid]::NewGuid().ToString()
    Invoke-RestMethod "$BaseUrl/api/v1/claims/$ClaimId/$Action" -Method Post -WebSession $Connection.Session -Headers $headers -ContentType 'application/json' -Body ($Body | ConvertTo-Json)
}

$customer = Connect-DemoUser 'th.claimant'
$policies = Invoke-RestMethod "$BaseUrl/api/v1/policies" -WebSession $customer.Session
$policy = $policies.items | Where-Object claimType -eq 'MOTOR' | Select-Object -First 1
$headers = @{} + $customer.Headers
$headers['Idempotency-Key'] = [guid]::NewGuid().ToString()
$preview = Invoke-RestMethod "$BaseUrl/api/v1/policies/$($policy.id)/document-checklist?incidentType=COLLISION" -WebSession $customer.Session
$declarations = @($preview.items | Where-Object required | ForEach-Object { @{code=$_.code; intent="UPLOAD_LATER"} })
$claim = Invoke-RestMethod "$BaseUrl/api/v1/claims" -Method Post -WebSession $customer.Session -Headers $headers -ContentType 'application/json' -Body (@{ policyId = $policy.id; incidentType="COLLISION"; checklistVersion=$preview.version; documentDeclarations=$declarations; incidentAt = '2026-11-30T08:30:00Z'; location = 'Bangkok'; description = 'Demo vehicle damage with supporting repair assessment.' } | ConvertTo-Json -Depth 6)
Write-Output "Created $($claim.reference): $($claim.status)"

$manager = Connect-DemoUser 'th.manager'
$detail = Invoke-RestMethod "$BaseUrl/api/v1/claims/$($claim.id)" -WebSession $manager.Session
$officers = Invoke-RestMethod "$BaseUrl/api/v1/teams/me/officers" -WebSession $manager.Session
$assigned = $officers | Where-Object id -eq $detail.assigneeId | Select-Object -First 1
if (-not $assigned) { throw 'Claim is queued because the demo team is at capacity. Resolve existing claims or adjust capacity before rerunning.' }
$officer = Connect-DemoUser $assigned.displayName
$claim = Send-ClaimAction $officer $claim.id 'start-review' $claim.version @{}
$claim = Send-ClaimAction $officer $claim.id 'information-requests' $claim.version @{ question = 'Please confirm the repair assessment.' }
$claim = Send-ClaimAction $customer $claim.id "information-requests/$($claim.openInformationRequest.id)/response" $claim.version @{ response = 'The garage confirmed the repair assessment.'; attachmentIds = @() }
$checklist = Invoke-RestMethod "$BaseUrl/api/v1/claims/$($claim.id)/document-checklist" -WebSession $officer.Session
foreach ($item in ($checklist.items | Where-Object required)) {
    $claim = Send-ClaimAction $officer $claim.id "document-checklist/$($item.id)/waiver" $claim.version @{waived=$true; reason="Demo assessment independently verified for this walkthrough."}
}
$claim = Send-ClaimAction $officer $claim.id 'approve' $claim.version @{ approvedAmount = '38000.00'; explanation = 'Approved repair costs after reviewing policy terms and evidence.' }
Write-Output "Approved $($claim.reference): waiting for the external payment simulator."

for ($attempt = 0; $attempt -lt 30; $attempt++) {
    $claim = Invoke-RestMethod "$BaseUrl/api/v1/claims/$($claim.id)" -WebSession $customer.Session
    if ($claim.status -eq 'SETTLED') { break }
    Start-Sleep -Seconds 2
}
if ($claim.status -ne 'SETTLED') { throw "Payment did not settle within 60 seconds. Current status: $($claim.status). Check backend, Kafka and simulator logs." }
Write-Output "Settled $($claim.reference): payment reference $($claim.payment.paymentReference)."
Write-Output "Claim ID: $($claim.id)"
