// Every function only queues its work on the main queue, since AppKit must run there and the AWT and Compose threads must never wait for it.

#import <AppKit/AppKit.h>
#import <WebKit/WebKit.h>
#include <stdatomic.h>
#include <stdint.h>

typedef void (*nikol_snapshot_done)(int64_t token, const uint8_t *pixels, int32_t width, int32_t height);

@interface NikolWebView : WKWebView
@property(nonatomic, weak) NSView *host;
@end

@interface NikolWebViewBox : NSObject <WKNavigationDelegate, WKUIDelegate>
@property(nonatomic, strong) NikolWebView *webView;
@property(nonatomic, weak) NSView *host;
@end

static NSHashTable<NikolWebViewBox *> *boxes;
static _Atomic int64_t lastForwardedMillis;

static BOOL isWebScheme(NSURL *url) {
  NSString *scheme = url.scheme.lowercaseString;
  return [scheme isEqualToString:@"http"] || [scheme isEqualToString:@"https"];
}

static BOOL holdsFocus(NSView *view) {
  NSResponder *responder = view.window.firstResponder;
  return [responder isKindOfClass:[NSView class]] && [(NSView *)responder isDescendantOf:view];
}

@implementation NikolWebView

// Command keys other than the editing ones belong to nikol's shortcuts, which AWT hears only as key events of its own view.
// Not a list of nikol's shortcuts: the user can change them in the settings, and this file cannot read those.
- (BOOL)performKeyEquivalent:(NSEvent *)event {
  NSView *host = self.host;
  if (host == nil || !holdsFocus(self) || !(event.modifierFlags & NSEventModifierFlagCommand)) return [super performKeyEquivalent:event];
  NSString *key = event.charactersIgnoringModifiers.lowercaseString;
  if ([@[ @"c", @"v", @"x", @"a", @"z" ] containsObject:key]) return [super performKeyEquivalent:event];
  atomic_store(&lastForwardedMillis, (int64_t)([NSDate date].timeIntervalSince1970 * 1000));
  [host keyDown:event];
  return YES;
}

@end

@implementation NikolWebViewBox

- (void)webView:(WKWebView *)webView
    decidePolicyForNavigationAction:(WKNavigationAction *)action
                    decisionHandler:(void (^)(WKNavigationActionPolicy))decisionHandler {
  NSURL *url = action.request.URL;
  BOOL mainFrame = action.targetFrame == nil || action.targetFrame.isMainFrame;
  NSString *scheme = url.scheme.lowercaseString;
  BOOL allowed = isWebScheme(url) || [url.absoluteString isEqualToString:@"about:blank"] ||
                 (!mainFrame && ([scheme isEqualToString:@"data"] || [scheme isEqualToString:@"blob"] || [scheme isEqualToString:@"about"]));
  if (action.shouldPerformDownload) allowed = NO;
  decisionHandler(allowed ? WKNavigationActionPolicyAllow : WKNavigationActionPolicyCancel);
}

- (void)webView:(WKWebView *)webView
    decidePolicyForNavigationResponse:(WKNavigationResponse *)response
                      decisionHandler:(void (^)(WKNavigationResponsePolicy))decisionHandler {
  decisionHandler(response.canShowMIMEType ? WKNavigationResponsePolicyAllow : WKNavigationResponsePolicyCancel);
}

// window.open and target="_blank" load in this view, since a new window would need a place and a way to close of its own.
- (WKWebView *)webView:(WKWebView *)webView
    createWebViewWithConfiguration:(WKWebViewConfiguration *)configuration
               forNavigationAction:(WKNavigationAction *)action
                    windowFeatures:(WKWindowFeatures *)features {
  if (isWebScheme(action.request.URL)) [webView loadRequest:action.request];
  return nil;
}

- (void)webView:(WKWebView *)webView
    requestMediaCapturePermissionForOrigin:(WKSecurityOrigin *)origin
                          initiatedByFrame:(WKFrameInfo *)frame
                                      type:(WKMediaCaptureType)type
                           decisionHandler:(void (^)(WKPermissionDecision))decisionHandler {
  decisionHandler(WKPermissionDecisionDeny);
}

@end

// One store for every web view, apart from Safari's and kept across launches; the identifier is fixed so that the next launch finds it.
static WKWebsiteDataStore *dataStore(void) {
  static WKWebsiteDataStore *store;
  if (store == nil) {
    NSUUID *identifier = [[NSUUID alloc] initWithUUIDString:@"6C1D2E0B-7A4F-4E55-9B8C-0D5E4F3A2B19"];
    store = [WKWebsiteDataStore dataStoreForIdentifier:identifier];
  }
  return store;
}

// WKWebView takes the keyboard on a click but does not give it back; a click anywhere else in the window hands it back to AWT's view.
static void watchClicks(void) {
  static id monitor;
  if (monitor != nil) return;
  monitor = [NSEvent addLocalMonitorForEventsMatchingMask:NSEventMaskLeftMouseDown | NSEventMaskRightMouseDown
                                                  handler:^NSEvent *(NSEvent *event) {
                                                    for (NikolWebViewBox *box in boxes) {
                                                      NikolWebView *view = box.webView;
                                                      if (view.window != event.window || view.hidden || !holdsFocus(view)) continue;
                                                      NSPoint point = [view convertPoint:event.locationInWindow fromView:nil];
                                                      if (!NSPointInRect(point, view.bounds) && box.host != nil) [view.window makeFirstResponder:box.host];
                                                    }
                                                    return event;
                                                  }];
}

static void onMain(dispatch_block_t block) { dispatch_async(dispatch_get_main_queue(), block); }

// inspectable lets Safari's Web Inspector attach to the page; the app passes it only when started for development.
void *nikol_webview_create(void *hostView, int32_t inspectable) {
  NikolWebViewBox *box = [NikolWebViewBox new];
  NSView *host = (__bridge NSView *)hostView;
  box.host = host;
  onMain(^{
    if (boxes == nil) boxes = [NSHashTable weakObjectsHashTable];
    [boxes addObject:box];
    watchClicks();
    WKWebViewConfiguration *configuration = [WKWebViewConfiguration new];
    configuration.websiteDataStore = dataStore();
    NikolWebView *view = [[NikolWebView alloc] initWithFrame:NSZeroRect configuration:configuration];
    view.host = host;
    view.navigationDelegate = box;
    view.UIDelegate = box;
    view.inspectable = inspectable != 0;
    view.hidden = YES;
    box.webView = view;
    [host addSubview:view];
  });
  return (__bridge_retained void *)box;
}

void nikol_webview_load(void *handle, const char *url) {
  NikolWebViewBox *box = (__bridge NikolWebViewBox *)handle;
  NSString *text = [NSString stringWithUTF8String:url];
  onMain(^{
    NSURL *target = [NSURL URLWithString:text];
    if (target != nil && isWebScheme(target)) [box.webView loadRequest:[NSURLRequest requestWithURL:target]];
  });
}

void nikol_webview_reload(void *handle) {
  NikolWebViewBox *box = (__bridge NikolWebViewBox *)handle;
  onMain(^{ [box.webView reload]; });
}

// x and y are in points from the top left of the host view, as Compose lays out.
void nikol_webview_set_frame(void *handle, double x, double y, double width, double height) {
  NikolWebViewBox *box = (__bridge NikolWebViewBox *)handle;
  onMain(^{
    NSView *host = box.host;
    if (host == nil) return;
    CGFloat top = host.isFlipped ? y : host.bounds.size.height - y - height;
    box.webView.frame = NSMakeRect(x, top, width, height);
  });
}

void nikol_webview_set_hidden(void *handle, int32_t hidden) {
  NikolWebViewBox *box = (__bridge NikolWebViewBox *)handle;
  onMain(^{
    NikolWebView *view = box.webView;
    if (hidden && holdsFocus(view) && box.host != nil) [view.window makeFirstResponder:box.host];
    view.hidden = hidden != 0;
  });
}

void nikol_webview_set_color_scheme(void *handle, int32_t scheme) {
  NikolWebViewBox *box = (__bridge NikolWebViewBox *)handle;
  onMain(^{
    NSAppearanceName name = scheme == 1 ? NSAppearanceNameAqua : scheme == 2 ? NSAppearanceNameDarkAqua : nil;
    box.webView.appearance = name == nil ? nil : [NSAppearance appearanceNamed:name];
  });
}

// Hands back premultiplied RGBA pixels at the backing scale, on the main thread; done must copy them before it returns.
void nikol_webview_snapshot(void *handle, int64_t token, nikol_snapshot_done done) {
  NikolWebViewBox *box = (__bridge NikolWebViewBox *)handle;
  onMain(^{
    if (box.webView == nil) {
      done(token, NULL, 0, 0);
      return;
    }
    [box.webView takeSnapshotWithConfiguration:nil
                             completionHandler:^(NSImage *image, NSError *error) {
                               CGImageRef cgImage = [image CGImageForProposedRect:NULL context:nil hints:nil];
                               if (cgImage == NULL) {
                                 done(token, NULL, 0, 0);
                                 return;
                               }
                               size_t width = CGImageGetWidth(cgImage), height = CGImageGetHeight(cgImage);
                               uint8_t *pixels = calloc(width * height, 4);
                               CGColorSpaceRef space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB);
                               CGContextRef context = pixels == NULL ? NULL : CGBitmapContextCreate(pixels, width, height, 8, width * 4, space,
                                                                            kCGImageAlphaPremultipliedLast | kCGBitmapByteOrder32Big);
                               if (context != NULL) {
                                 CGContextDrawImage(context, CGRectMake(0, 0, width, height), cgImage);
                                 done(token, pixels, (int32_t)width, (int32_t)height);
                                 CGContextRelease(context);
                               } else {
                                 done(token, NULL, 0, 0);
                               }
                               CGColorSpaceRelease(space);
                               free(pixels);
                             }];
  });
}

// When the last command key was handed to AWT, in milliseconds since 1970, as AWT stamps its key events.
// AWT delivers the key later on its own thread, so this time, not a flag, tells nikol which of its key events came from a page.
int64_t nikol_webview_last_forwarded_key(void) { return atomic_load(&lastForwardedMillis); }

void nikol_webview_clear_data(void) {
  onMain(^{
    [dataStore() removeDataOfTypes:[WKWebsiteDataStore allWebsiteDataTypes] modifiedSince:[NSDate distantPast] completionHandler:^{}];
  });
}

void nikol_webview_close(void *handle) {
  NikolWebViewBox *box = (__bridge_transfer NikolWebViewBox *)handle;
  onMain(^{
    NikolWebView *view = box.webView;
    if (holdsFocus(view) && box.host != nil) [view.window makeFirstResponder:box.host];
    [view stopLoading];
    view.navigationDelegate = nil;
    view.UIDelegate = nil;
    [view removeFromSuperview];
    [boxes removeObject:box];
    box.webView = nil;
  });
}
