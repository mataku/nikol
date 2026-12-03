// Prints the number of the largest ordinary window of a process, as `screencapture -l` takes it.
// Read from the window list rather than asked of the app: AppKit keeps the number on the NSWindow, which the JVM reaches only through its own private classes.
import CoreGraphics
import Foundation

guard CommandLine.arguments.count == 2, let pid = Int(CommandLine.arguments[1]) else {
  FileHandle.standardError.write("usage: window-id <pid>\n".data(using: .utf8)!)
  exit(2)
}
let windows = (CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements], kCGNullWindowID) as? [[String: Any]]) ?? []

func number(_ window: [String: Any], _ key: CFString) -> Double {
  (window[key as String] as? NSNumber)?.doubleValue ?? 0
}

func area(_ window: [String: Any]) -> Double {
  let bounds = window[kCGWindowBounds as String] as? [String: Any] ?? [:]
  return ((bounds["Width"] as? NSNumber)?.doubleValue ?? 0) * ((bounds["Height"] as? NSNumber)?.doubleValue ?? 0)
}

let own = windows.filter { Int(number($0, kCGWindowOwnerPID)) == pid && number($0, kCGWindowLayer) == 0 }
guard let largest = own.max(by: { area($0) < area($1) }) else { exit(1) }
print(Int(number(largest, kCGWindowNumber)))
