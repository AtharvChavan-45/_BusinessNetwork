package com.fbn.booking;

import com.fbn.booking.BookingEntities.*;
import com.fbn.booking.BookingRepositories.*;
import com.fbn.business.BusinessRepositories.BusinessRepository;
import com.fbn.catalog.CatalogRepositories.ServiceRepository;
import com.fbn.company.CompanyRepository;
import com.fbn.config.FbnProperties;
import com.fbn.customer.CustomerRepository;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;

/** Generates a booking invoice / receipt PDF from database records. */
@Service
public class InvoiceService {
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
    private final BookingItemRepository items;
    private final PaymentRepository payments;
    private final CustomerRepository customers;
    private final BusinessRepository businesses;
    private final ServiceRepository services;
    private final CompanyRepository companies;
    private final FbnProperties props;

    public InvoiceService(BookingItemRepository items, PaymentRepository payments, CustomerRepository customers, BusinessRepository businesses,
                          ServiceRepository services, CompanyRepository companies, FbnProperties props) {
        this.items = items;
        this.payments = payments;
        this.customers = customers;
        this.businesses = businesses;
        this.services = services;
        this.companies = companies;
        this.props = props;
    }

    public byte[] invoice(Booking b) {
        var company = companies.findById(props.companyId()).orElseThrow();
        var customer = customers.findById(b.getCustomerId()).orElseThrow();
        var business = businesses.findById(b.getBusinessId()).orElseThrow();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
        PdfWriter.getInstance(doc, out);
        doc.open();
        Font h1 = new Font(Font.HELVETICA, 18, Font.BOLD, new Color(15, 23, 42));
        Font bold = new Font(Font.HELVETICA, 10, Font.BOLD);
        Font normal = new Font(Font.HELVETICA, 10);
        Font small = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.GRAY);
        doc.add(new Paragraph(company.getCompanyName(), h1));
        doc.add(new Paragraph(business.getBusinessName() + " · " + nz(company.getRegisteredAddress()), normal));
        if (company.getGstNumber() != null) doc.add(new Paragraph("GSTIN: " + company.getGstNumber(), normal));
        doc.add(new Paragraph(" "));
        doc.add(new Paragraph("INVOICE / BOOKING RECEIPT  " + b.getBookingNumber(), bold));
        doc.add(new Paragraph("Issued: " + DT.format(java.time.ZonedDateTime.now(props.zone())), normal));
        doc.add(new Paragraph("Customer: " + customer.getFullName() + " (" + customer.getCustomerCode() + ")" + (customer.getPhone() == null ? "" : ", " + customer.getPhone()), normal));
        doc.add(new Paragraph("Service period: " + DT.format(b.getServiceStart().atZone(props.zone())) + " – " + DT.format(b.getServiceEnd().atZone(props.zone())), normal));
        if (b.getEventLocation() != null) doc.add(new Paragraph("Location: " + b.getEventLocation(), normal));
        doc.add(new Paragraph("Status: " + b.getBookingStatus() + " · Payment: " + b.getPaymentStatus(), normal));
        doc.add(new Paragraph(" "));

        PdfPTable t = new PdfPTable(new float[]{4, 1.3f, 1.3f, 1.6f, 1.8f});
        t.setWidthPercentage(100);
        for (String h : new String[]{"Service", "Qty", "Units", "Rate (₹)", "Amount (₹)"}) {
            PdfPCell c = new PdfPCell(new Phrase(h, bold));
            c.setBackgroundColor(new Color(241, 245, 249));
            t.addCell(c);
        }
        for (BookingItem i : items.findByBookingId(b.getId())) {
            t.addCell(new Phrase(services.findById(i.getServiceId()).map(s -> s.getServiceName()).orElse("—") + " (" + i.getPricingType() + ")", normal));
            t.addCell(new Phrase(String.valueOf(i.getQuantity()), normal));
            t.addCell(new Phrase(i.getBillableUnits().stripTrailingZeros().toPlainString(), normal));
            t.addCell(new Phrase(i.getUnitPrice().toPlainString(), normal));
            t.addCell(new Phrase(i.getSubtotal().toPlainString(), normal));
        }
        doc.add(t);
        doc.add(new Paragraph(" "));
        doc.add(new Paragraph("Total: ₹" + b.getTotalAmount().toPlainString(), bold));
        doc.add(new Paragraph("Paid: ₹" + b.getAmountPaid().toPlainString() + "   Refunded: ₹" + b.getAmountRefunded().toPlainString()
                + "   Balance due: ₹" + PaymentService.outstanding(b).max(java.math.BigDecimal.ZERO).toPlainString(), normal));
        doc.add(new Paragraph(" "));
        for (Payment p : payments.findByBookingIdOrderByCreatedAt(b.getId())) {
            if (!"CREATED".equals(p.getPaymentStatus())) {
                doc.add(new Paragraph(p.getPaymentNumber() + " · " + p.getPaymentMethod() + " · ₹" + p.getAmount() + " · " + p.getPaymentStatus()
                        + (p.getPaymentDate() == null ? "" : " · " + DT.format(p.getPaymentDate().atZone(props.zone()))), small));
            }
        }
        doc.add(new Paragraph(" "));
        doc.add(new Paragraph("This is a computer-generated document from the Friends Business Network platform.", small));
        doc.close();
        return out.toByteArray();
    }

    private static String nz(String s) { return s == null ? "" : s; }
}
