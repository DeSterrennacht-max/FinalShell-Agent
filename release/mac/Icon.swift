import Foundation
import CoreGraphics
import ImageIO
import UniformTypeIdentifiers

let dest=URL(fileURLWithPath:CommandLine.arguments[1])
for n in [16,32,128,256,512] {
    for scale in [1,2] {
        let size=n*scale
        let cs=CGColorSpaceCreateDeviceRGB()
        let g=CGContext(data:nil,width:size,height:size,bitsPerComponent:8,bytesPerRow:0,space:cs,bitmapInfo:CGImageAlphaInfo.premultipliedLast.rawValue)!
        g.scaleBy(x:CGFloat(size)/1024,y:CGFloat(size)/1024)
        let body=CGPath(roundedRect:CGRect(x:90,y:90,width:844,height:844),cornerWidth:190,cornerHeight:190,transform:nil)
        g.saveGState()
        g.setShadow(offset:CGSize(width:0,height:-16),blur:32,color:CGColor(gray:0,alpha:0.25))
        g.addPath(body);g.fillPath();g.restoreGState()
        g.addPath(body);g.clip()
        let colors=[CGColor(red:0.09,green:0.29,blue:0.42,alpha:1),CGColor(red:0.03,green:0.075,blue:0.17,alpha:1)]
        g.drawLinearGradient(CGGradient(colorsSpace:cs,colors:colors as CFArray,locations:nil)!,start:CGPoint(x:180,y:910),end:CGPoint(x:745,y:100),options:[.drawsBeforeStartLocation,.drawsAfterEndLocation])
        g.setLineCap(.round);g.setLineJoin(.round)
        g.setStrokeColor(CGColor(gray:1,alpha:0.95));g.setLineWidth(64)
        g.move(to:CGPoint(x:245,y:678));g.addLine(to:CGPoint(x:395,y:525));g.addLine(to:CGPoint(x:245,y:372));g.strokePath()
        g.setLineWidth(58);g.setStrokeColor(CGColor(red:0.34,green:0.9,blue:0.8,alpha:1))
        g.strokeEllipse(in:CGRect(x:534,y:525,width:226,height:226))
        g.move(to:CGPoint(x:647,y:520));g.addLine(to:CGPoint(x:647,y:287))
        g.move(to:CGPoint(x:647,y:305));g.addLine(to:CGPoint(x:723,y:305))
        g.move(to:CGPoint(x:647,y:405));g.addLine(to:CGPoint(x:701,y:405));g.strokePath()
        let url=dest.appendingPathComponent("icon_\(n)x\(n)"+(scale==1 ? "" : "@2x")+".png")
        let output=CGImageDestinationCreateWithURL(url as CFURL,UTType.png.identifier as CFString,1,nil)!
        CGImageDestinationAddImage(output,g.makeImage()!,nil)
        guard CGImageDestinationFinalize(output) else {exit(1)}
    }
}
