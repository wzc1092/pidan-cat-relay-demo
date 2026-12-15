'use strict'
// No title, location, or thumbnail is shown on a shared device's home screen.
function showLocalLink() {
  const link = document.getElementById('local-link')
  try { link.hidden = !localStorage.getItem('relay.pendingHome.v1') }
  catch { link.hidden = true }
}
window.addEventListener('pageshow', showLocalLink)
window.addEventListener('storage', showLocalLink)
